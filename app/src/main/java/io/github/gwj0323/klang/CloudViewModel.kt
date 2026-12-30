package io.github.gwj0323.klang

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.gwj0323.klang.cloud.QrCode
import io.github.gwj0323.klang.cloud.QrState
import io.github.gwj0323.klang.model.Album
import io.github.gwj0323.klang.model.AlbumPage
import io.github.gwj0323.klang.model.Artist
import io.github.gwj0323.klang.model.ArtistPage
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 一块异步加载的数据。 */
sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

data class HomeState(
    val neteaseDaily: Load<List<Song>> = Load.Idle,
    val neteasePlaylists: Load<List<CloudPlaylist>> = Load.Idle,
    val qqRadar: Load<List<Song>> = Load.Idle,
    val qqPlaylists: Load<List<CloudPlaylist>> = Load.Idle,
    /** 推荐歌单（网易云，未登录也有）。 */
    val recommendPlaylists: Load<List<CloudPlaylist>> = Load.Idle,
    /** 官方排行榜（带前三首）。 */
    val toplists: Load<List<CloudPlaylist>> = Load.Idle,
    /** 热门歌单。 */
    val hotPlaylists: Load<List<CloudPlaylist>> = Load.Idle,
    /** 新歌速递。 */
    val newSongs: Load<List<Song>> = Load.Idle,
    /** B 站音乐区热门（不用登录）。 */
    val biliHot: Load<List<Song>> = Load.Idle,
    /** B 站收藏夹 + 稍后再看。 */
    val biliPlaylists: Load<List<CloudPlaylist>> = Load.Idle,
)

/** 搜索结果分类。 */
enum class SearchTab(val label: String) { Songs("单曲"), Artists("歌手"), Albums("专辑"), Playlists("歌单") }

data class QrUi(
    val source: SongSource,
    val mode: String,
    val image: Bitmap? = null,
    val state: QrState = QrState.Waiting,
    val message: String = "",
    val loading: Boolean = true,
    /** 本张二维码预计失效的时间（elapsedRealtime 毫秒）；0 = 未知。 */
    val expiresAt: Long = 0L,
    /** 本次登录里已经自动换过几张二维码。 */
    val autoRefreshes: Int = 0,
    /** 网络不稳：最近几次查询失败，但还在重试。 */
    val unstable: Boolean = false,
)

/** 云端：账号、首页推荐与歌单、搜索、歌单详情、扫码登录。 */
@androidx.annotation.OptIn(UnstableApi::class)
class CloudViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app.graph
    val netease = g.netease
    val qq = g.qq

    val bili = g.bili

    val neteaseAccount = netease.account
    val qqAccount = qq.account
    val biliAccount = bili.account

    // 必须在 init 之前初始化：init 里会立即（同步）开始加载首页，用到这个缓存
    private val cache = g.listCache

    private val _home = MutableStateFlow(HomeState())
    val home: StateFlow<HomeState> = _home.asStateFlow()

    init {
        viewModelScope.launch { neteaseAccount.collectLatest { loadNeteaseHome() } }
        viewModelScope.launch { qqAccount.collectLatest { loadQqHome() } }
        viewModelScope.launch { biliAccount.collectLatest { loadBiliHome() } }
    }

    /** 首页内容是哪一天的。 */
    private var homeDay = today()

    /** 回到前台时调用：软件一直留在后台、过了零点，首页换成当天的内容。 */
    fun refreshHomeIfNewDay() {
        if (homeDay != today()) refreshHome()
    }

    /** 热门歌单在当天那一批的基础上又往后换了几批。 */
    private var hotShift = 0

    /** 下拉刷新：热门歌单换下一批，其他内容照常刷新。 */
    fun pullRefreshHome() {
        hotShift++
        refreshHome()
    }

    fun refreshHome() {
        homeDay = today()
        loadNeteaseHome()
        loadQqHome()
        loadBiliHome()
    }

    private fun loadBiliHome() {
        // 不按天分开存：偶尔被风控拦下时，还能显示上一次的榜单
        refreshInto({ cache.songs("bili_hot_v2") }, { bili.musicHot().ifEmpty { error("榜单加载失败") } }, { cache.saveSongs("bili_hot_v2", it) }) { r ->
            _home.update { it.copy(biliHot = r) }
        }
        if (!bili.isLoggedIn) {
            _home.update { it.copy(biliPlaylists = Load.Idle) }
            return
        }
        refreshInto({ cache.playlists("bili_playlists") }, { bili.userPlaylists() }, { cache.savePlaylists("bili_playlists", it) }) { r ->
            _home.update { it.copy(biliPlaylists = r) }
        }
    }

    private fun today() = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.ROOT).format(java.util.Date())

    /**
     * 先显示缓存，再联网刷新（对应 Windows 版：打开过的列表瞬间出来，后台拿到新的再换上）。
     * 联网失败而有缓存时保留缓存，不把已经显示的内容换成错误提示。
     */
    private fun <T> refreshInto(
        cached: suspend () -> T?,
        fetch: suspend () -> T,
        save: suspend (T) -> Unit,
        set: (Load<T>) -> Unit,
    ) {
        viewModelScope.launch {
            val c = cached()
            set(if (c != null) Load.Done(c) else Load.Loading)
            val r = load(fetch)
            when {
                r is Load.Done -> {
                    if (r.value != c) set(r)
                    save(r.value)
                }
                c == null -> set(r)
            }
        }
    }

    private fun loadNeteaseHome() {
        val recKey = "netease_recpl_${today()}_${if (netease.isLoggedIn) "u" else "g"}"
        refreshInto({ cache.playlists(recKey) }, { netease.recommendPlaylists() }, { cache.savePlaylists(recKey, it) }) { r ->
            _home.update { it.copy(recommendPlaylists = r) }
        }
        // 公共内容：不分登录与否，按天缓存
        val d = today()
        refreshInto({ cache.playlists("netease_top_$d") }, { netease.toplists().ifEmpty { error("排行榜加载失败") } }, { cache.savePlaylists("netease_top_$d", it) }) { r ->
            _home.update { it.copy(toplists = r) }
        }
        loadHotPlaylists()
        refreshInto({ cache.songs("netease_new_$d") }, { netease.newSongs() }, { cache.saveSongs("netease_new_$d", it) }) { r ->
            _home.update { it.copy(newSongs = r) }
        }
        if (!netease.isLoggedIn) {
            _home.update { it.copy(neteaseDaily = Load.Idle, neteasePlaylists = Load.Idle) }
            return
        }
        // 每日推荐按日期存，过了零点就是新的一份
        val dailyKey = "netease_daily_${today()}"
        refreshInto({ cache.songs(dailyKey) }, { netease.dailyRecommend() }, { cache.saveSongs(dailyKey, it) }) { r -> _home.update { it.copy(neteaseDaily = r) } }
        refreshInto({ cache.playlists("netease_playlists") }, { netease.userPlaylists() }, { cache.savePlaylists("netease_playlists", it) }) { r ->
            _home.update { it.copy(neteasePlaylists = r) }
        }
    }

    /** 热门歌单分 [HOT_BATCHES] 批，每天换一批。 */
    private fun loadHotPlaylists() {
        val now = System.currentTimeMillis()
        val day = (now + java.util.TimeZone.getDefault().getOffset(now)) / 86_400_000L
        val shift = hotShift
        val batch = ((day + shift) % HOT_BATCHES).toInt()
        val key = "netease_hot_${today()}"
        refreshInto(
            // 已经显示着的先留着，新的一批到了再换
            { (_home.value.hotPlaylists as? Load.Done)?.value ?: cache.playlists(key) },
            { netease.hotPlaylists(batch = batch).ifEmpty { error("歌单加载失败") } },
            // 只存当天的那一批，重新打开时先看到的就和随后加载的一致
            { if (shift == 0) cache.savePlaylists(key, it) },
        ) { r ->
            // 连着下拉时，只认最后一次
            if (shift == hotShift) _home.update { it.copy(hotPlaylists = r) }
        }
    }

    private fun loadQqHome() {
        if (!qq.isLoggedIn) {
            _home.update { it.copy(qqRadar = Load.Idle, qqPlaylists = Load.Idle) }
            return
        }
        val radarKey = "qq_radar_${today()}"
        refreshInto({ cache.songs(radarKey) }, { qq.radarRecommend() }, { cache.saveSongs(radarKey, it) }) { r -> _home.update { it.copy(qqRadar = r) } }
        refreshInto({ cache.playlists("qq_playlists") }, { qq.userPlaylists() }, { cache.savePlaylists("qq_playlists", it) }) { r ->
            _home.update { it.copy(qqPlaylists = r) }
        }
    }

    private suspend fun <T> load(block: suspend () -> T): Load<T> =
        runCatching { block() }.fold({ Load.Done(it) }, { Load.Failed(it.message ?: "网络错误") })

    // ---------------- 歌单详情 ----------------

    private val _playlist = MutableStateFlow<Load<List<Song>>>(Load.Idle)
    val playlist: StateFlow<Load<List<Song>>> = _playlist.asStateFlow()
    private var playlistJob: Job? = null

    /** 歌单：先显示缓存（瞬间），后台拉最新的，歌曲或顺序变了才替换。 */
    fun openPlaylist(p: CloudPlaylist) {
        val key = "${p.source.key}_pl_${p.id}"
        playlistJob?.cancel()
        playlistJob = viewModelScope.launch {
            val cached = cache.songs(key)
            _playlist.value = if (cached != null) Load.Done(cached) else Load.Loading
            val r = load {
                when (p.source) {
                    SongSource.NETEASE -> netease.playlistTracks(p.id)
                    SongSource.QQ -> qq.playlistTracks(p.id)
                    SongSource.BILIBILI -> bili.playlistTracks(p.id)
                    SongSource.LOCAL -> emptyList()
                }
            }
            when {
                r is Load.Done && r.value.isNotEmpty() -> {
                    if (cached == null || !io.github.gwj0323.klang.data.ListCache.same(cached, r.value)) _playlist.value = r
                    cache.saveSongs(key, r.value)
                }
                cached == null -> _playlist.value = r
            }
        }
    }

    // ---------------- 歌手 / 专辑 ----------------

    private val _artists = MutableStateFlow<Map<String, Load<ArtistPage>>>(emptyMap())
    val artists: StateFlow<Map<String, Load<ArtistPage>>> = _artists.asStateFlow()

    private val _albums = MutableStateFlow<Map<String, Load<AlbumPage>>>(emptyMap())
    val albums: StateFlow<Map<String, Load<AlbumPage>>> = _albums.asStateFlow()

    /** 打开歌手页（同一歌手已加载过就直接用；force = 重试）。 */
    fun openArtist(source: SongSource, id: String, force: Boolean = false) {
        val key = "${source.key}:$id"
        if (!force && _artists.value[key] is Load.Done) return
        _artists.update { it + (key to Load.Loading) }
        viewModelScope.launch {
            val r = load {
                when (source) {
                    SongSource.NETEASE -> netease.artistPage(id)
                    SongSource.QQ -> qq.artistPage(id)
                    SongSource.BILIBILI -> bili.artistPage(id)
                    SongSource.LOCAL -> error("本地歌曲没有歌手页")
                }
            }
            _artists.update { it + (key to r) }
        }
    }

    fun openAlbum(source: SongSource, id: String, force: Boolean = false) {
        val key = "${source.key}:$id"
        if (!force && _albums.value[key] is Load.Done) return
        _albums.update { it + (key to Load.Loading) }
        viewModelScope.launch {
            val r = load {
                when (source) {
                    SongSource.NETEASE -> netease.albumPage(id)
                    SongSource.QQ -> qq.albumPage(id)
                    SongSource.BILIBILI -> bili.albumPage(id)
                    SongSource.LOCAL -> error("本地歌曲没有专辑页")
                }
            }
            _albums.update { it + (key to r) }
        }
    }

    /** 歌曲上没有歌手 ID（老缓存 / 本地歌）：按名字搜一下第一个匹配的歌手。 */
    suspend fun findArtistId(source: SongSource, name: String): String? = runCatching {
        val first = name.split(" / ", "/", "、").first().trim()
        when (source) {
            SongSource.NETEASE -> netease.searchArtists(first, 5)
            SongSource.QQ -> qq.searchArtists(first, 5)
            SongSource.BILIBILI -> bili.searchUsers(first, 5)
            SongSource.LOCAL -> emptyList()
        }.let { list -> list.firstOrNull { it.name.equals(first, true) } ?: list.firstOrNull() }?.id
    }.getOrNull()

    // ---------------- 搜索 ----------------

    private val _searchSource = MutableStateFlow(SongSource.NETEASE)
    val searchSource: StateFlow<SongSource> = _searchSource.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchTab = MutableStateFlow(SearchTab.Songs)
    val searchTab: StateFlow<SearchTab> = _searchTab.asStateFlow()

    /** 已提交的搜索词（输入框里在改但还没按搜索时，结果仍对应这个词）。 */
    private val _submitted = MutableStateFlow("")
    val submitted: StateFlow<String> = _submitted.asStateFlow()

    private val _searchResults = MutableStateFlow<Load<List<Song>>>(Load.Idle)
    val searchResults: StateFlow<Load<List<Song>>> = _searchResults.asStateFlow()
    private val _artistResults = MutableStateFlow<Load<List<Artist>>>(Load.Idle)
    val artistResults: StateFlow<Load<List<Artist>>> = _artistResults.asStateFlow()
    private val _albumResults = MutableStateFlow<Load<List<Album>>>(Load.Idle)
    val albumResults: StateFlow<Load<List<Album>>> = _albumResults.asStateFlow()
    private val _playlistResults = MutableStateFlow<Load<List<CloudPlaylist>>>(Load.Idle)
    val playlistResults: StateFlow<Load<List<CloudPlaylist>>> = _playlistResults.asStateFlow()
    private val searchJobs = HashMap<SearchTab, Job>()
    /** 每个分类的结果对应的（来源, 词），换分类时只在不一致时重新搜。 */
    private val loadedFor = HashMap<SearchTab, Pair<SongSource, String>>()

    private val _hot = MutableStateFlow<Load<List<String>>>(Load.Idle)
    val hotSearches: StateFlow<Load<List<String>>> = _hot.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()
    private var suggestJob: Job? = null

    private val _history = MutableStateFlow(g.settings.searchHistory.value.split('\n').filter { it.isNotBlank() })
    val searchHistory: StateFlow<List<String>> = _history.asStateFlow()

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
        suggestJob?.cancel()
        val kw = q.trim()
        if (kw.isEmpty() || kw == _submitted.value || _searchSource.value != SongSource.NETEASE) {
            _suggestions.value = emptyList()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(280)
            _suggestions.value = runCatching { netease.suggest(kw) }.getOrDefault(emptyList()).take(8)
        }
    }

    fun setSearchSource(s: SongSource) {
        _searchSource.value = s
        // 本地只有歌曲
        if (s == SongSource.LOCAL) _searchTab.value = SearchTab.Songs
        // B 站只有视频和 UP 主
        if (s == SongSource.BILIBILI && _searchTab.value != SearchTab.Artists) _searchTab.value = SearchTab.Songs
        loadHot()
        if (_submitted.value.isNotBlank()) runSearch(_searchTab.value, force = true)
    }

    fun setSearchTab(t: SearchTab) {
        _searchTab.value = t
        if (_submitted.value.isNotBlank()) runSearch(t, force = false)
    }

    /** 提交搜索（按键盘搜索 / 点热搜 / 点历史）。 */
    fun search(keyword: String? = null) {
        keyword?.let { _searchQuery.value = it }
        val q = _searchQuery.value.trim()
        if (q.isEmpty()) return
        suggestJob?.cancel()
        _suggestions.value = emptyList()
        _submitted.value = q
        remember(q)
        runSearch(_searchTab.value, force = true)
    }

    fun retrySearch() = runSearch(_searchTab.value, force = true)

    private fun runSearch(tab: SearchTab, force: Boolean) {
        val q = _submitted.value
        val src = _searchSource.value
        if (!force && loadedFor[tab] == (src to q)) return
        loadedFor[tab] = src to q
        searchJobs[tab]?.cancel()
        searchJobs[tab] = viewModelScope.launch {
            when (tab) {
                SearchTab.Songs -> {
                    _searchResults.value = Load.Loading
                    _searchResults.value = load {
                        when (src) {
                            SongSource.NETEASE -> netease.search(q)
                            SongSource.QQ -> qq.search(q)
                            SongSource.BILIBILI -> bili.search(q)
                            SongSource.LOCAL -> g.localLibrary.load(g.downloads.items.value).filter {
                                it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
                            }
                        }
                    }
                }
                SearchTab.Artists -> {
                    _artistResults.value = Load.Loading
                    _artistResults.value = load {
                        when (src) {
                            SongSource.QQ -> qq.searchArtists(q)
                            SongSource.BILIBILI -> bili.searchUsers(q)
                            else -> netease.searchArtists(q)
                        }
                    }
                }
                SearchTab.Albums -> {
                    _albumResults.value = Load.Loading
                    _albumResults.value = load {
                        when (src) {
                            SongSource.QQ -> qq.searchAlbums(q)
                            SongSource.BILIBILI -> emptyList()
                            else -> netease.search(q, 60).albumsFromSongs()
                        }
                    }
                }
                SearchTab.Playlists -> {
                    _playlistResults.value = Load.Loading
                    _playlistResults.value = load {
                        when (src) {
                            SongSource.QQ -> qq.searchPlaylists(q)
                            SongSource.BILIBILI -> emptyList()
                            else -> netease.searchPlaylists(q)
                        }
                    }
                }
            }
        }
    }

    /** 网易云的专辑搜索接口已失效：从歌曲结果里按专辑归并。 */
    private fun List<Song>.albumsFromSongs(): List<Album> = filter { it.cloudAlbumId != null && it.album.isNotBlank() }
        .groupBy { it.cloudAlbumId!! }
        .map { (id, songs) ->
            val s = songs.first()
            Album(s.source, id, s.album, s.artist, s.artistId, s.coverUrl, trackCount = 0)
        }

    fun loadHot(force: Boolean = false) {
        if (!force && _hot.value is Load.Done && hotFor == _searchSource.value) return
        val src = _searchSource.value
        hotFor = src
        if (src == SongSource.LOCAL) {
            _hot.value = Load.Done(emptyList())
            return
        }
        _hot.value = Load.Loading
        viewModelScope.launch {
            _hot.value = load {
                when (src) {
                    SongSource.QQ -> qq.hotSearches()
                    SongSource.BILIBILI -> bili.hotSearches()
                    else -> netease.hotSearches()
                }.take(20)
            }
        }
    }
    private var hotFor: SongSource? = null

    private fun remember(q: String) {
        val list = (listOf(q) + _history.value.filterNot { it.equals(q, true) }).take(20)
        _history.value = list
        g.settings.searchHistory.value = list.joinToString("\n")
    }

    fun removeHistory(q: String) {
        _history.value = _history.value - q
        g.settings.searchHistory.value = _history.value.joinToString("\n")
    }

    fun clearHistory() {
        _history.value = emptyList()
        g.settings.searchHistory.value = ""
    }

    /** 清空输入，回到热搜 / 历史。 */
    fun clearSearch() {
        _searchQuery.value = ""
        _submitted.value = ""
        _suggestions.value = emptyList()
        loadedFor.clear()
        _searchResults.value = Load.Idle
        _artistResults.value = Load.Idle
        _albumResults.value = Load.Idle
        _playlistResults.value = Load.Idle
    }

    // ---------------- 扫码登录 ----------------

    private val _qr = MutableStateFlow<QrUi?>(null)
    val qr: StateFlow<QrUi?> = _qr.asStateFlow()
    private var qrJob: Job? = null

    /**
     * 扫码登录。source = 网易云 / QQ 音乐 / B 站；mode：QQ 音乐用 "wx" / "qq"。
     *
     * 有效性：除了服务端返回“已过期”，本地也按各平台二维码的有效期计时，到点没扫就当过期
     * （有的平台过期后只是一直返回“等待扫码”，光靠服务端判断会让用户对着一张废码扫半天）。
     * 过期后自动换一张新码，最多连续自动换 [MAX_AUTO_REFRESH] 次（避免页面一直开着无限请求），
     * 之后停在“已过期”，点二维码或“刷新”按钮手动换。已扫码待确认时不自动换，等手机上的操作。
     * 网络抖动不算失败：连续失败 [MAX_POLL_FAILURES] 次才报错。
     */
    fun startQr(source: SongSource, mode: String = "app") = runQr(source, mode, autoRefreshes = 0)

    /** 手动刷新：重新计自动刷新次数。 */
    fun refreshQr() {
        val q = _qr.value ?: return
        runQr(q.source, q.mode, autoRefreshes = 0)
    }

    private fun runQr(source: SongSource, mode: String, autoRefreshes: Int) {
        qrJob?.cancel()
        // 换码时保留旧图（盖一层加载中），页面不会闪成空白
        val old = _qr.value?.takeIf { it.source == source && it.mode == mode }?.image
        _qr.value = QrUi(source, mode, image = old, loading = true, autoRefreshes = autoRefreshes)
        qrJob = viewModelScope.launch {
            var refreshes = autoRefreshes
            while (isActive) {
                val code: QrCode? = withRetry {
                    when (source) {
                        SongSource.NETEASE -> netease.createQr()
                        SongSource.BILIBILI -> bili.createQr()
                        else -> qq.createQr(mode)
                    }
                }
                if (code == null) {
                    _qr.value = QrUi(source, mode, state = QrState.Error, message = "获取二维码失败，请检查网络", loading = false, autoRefreshes = refreshes)
                    return@launch
                }
                val bmp = withContext(Dispatchers.Default) {
                    code.image?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: code.content?.let(::renderQr)
                }
                if (bmp == null) {
                    _qr.value = QrUi(source, mode, state = QrState.Error, message = "二维码图片无法显示", loading = false, autoRefreshes = refreshes)
                    return@launch
                }
                val expiresAt = SystemClock.elapsedRealtime() + qrLifetimeMs(source, mode)
                _qr.value = QrUi(source, mode, bmp, QrState.Waiting, loading = false, expiresAt = expiresAt, autoRefreshes = refreshes)

                when (pollUntilDone(source, mode, code.key, expiresAt)) {
                    QrState.Expired -> {
                        if (refreshes >= MAX_AUTO_REFRESH) {
                            _qr.update { it?.copy(state = QrState.Expired, message = "", unstable = false) }
                            return@launch
                        }
                        refreshes++
                        _qr.update { it?.copy(loading = true, message = "二维码已过期，正在换一张…") }
                    }
                    else -> return@launch // 成功 / 失败：状态已经写进 _qr
                }
            }
        }
    }

    /** 轮询一张码直到有结果；返回最终状态（Expired 表示需要换码）。 */
    private suspend fun pollUntilDone(source: SongSource, mode: String, key: String, expiresAt: Long): QrState {
        var failures = 0
        var scanned = false
        // 微信是长轮询（服务端会挂起约 25 秒），其余每 2 秒查一次
        val longPoll = source == SongSource.QQ && mode == "wx"
        while (currentCoroutineContext().isActive) {
            if (!longPoll) delay(2000)
            // 本地计时到点：没扫码就直接换；已扫码再给 30 秒等手机确认
            val now = SystemClock.elapsedRealtime()
            if (now >= expiresAt && (!scanned || now >= expiresAt + 30_000)) return QrState.Expired
            val r = when (source) {
                SongSource.NETEASE -> netease.pollQr(key)
                SongSource.BILIBILI -> bili.pollQr(key)
                else -> qq.pollQr(key)
            }
            if (r.transient) {
                failures++
                if (failures >= MAX_POLL_FAILURES) {
                    _qr.update { it?.copy(state = QrState.Error, message = "网络连接失败，请检查网络后刷新", unstable = false) }
                    return QrState.Error
                }
                _qr.update { it?.copy(unstable = true) }
                if (longPoll) delay(2000)
                continue
            }
            failures = 0
            if (r.state == QrState.Scanned) scanned = true
            if (r.state == QrState.Expired) return QrState.Expired
            _qr.update { it?.copy(state = r.state, message = r.message, unstable = false) }
            if (r.state == QrState.Success || r.state == QrState.Error) return r.state
        }
        return QrState.Error
    }

    private suspend fun <T> withRetry(block: suspend () -> T?): T? {
        repeat(3) { attempt ->
            runCatching { block() }.getOrNull()?.let { return it }
            if (attempt < 2) delay(800L * (attempt + 1))
        }
        return null
    }

    /** 各平台二维码的有效期（略短于官方值，宁可早一点换码，也不让用户扫到已失效的码）。 */
    private fun qrLifetimeMs(source: SongSource, mode: String): Long = when (source) {
        SongSource.BILIBILI -> 170_000L // 官方 180 秒
        SongSource.NETEASE -> 170_000L // 约 3 分钟
        SongSource.QQ -> if (mode == "wx") 280_000L else 110_000L // 微信约 5 分钟，QQ 约 2 分钟
        SongSource.LOCAL -> 120_000L
    }

    fun cancelQr() {
        qrJob?.cancel()
        _qr.value = null
    }

    suspend fun loginNeteaseWithCookie(input: String): Result<Unit> = netease.loginWithCookie(input)

    fun logout(source: SongSource) {
        when (source) {
            SongSource.NETEASE -> netease.logout()
            SongSource.QQ -> qq.logout()
            SongSource.BILIBILI -> bili.logout()
            SongSource.LOCAL -> Unit
        }
        viewModelScope.launch { cache.clear(source) }
    }

    private companion object {
        /** 一次登录里最多自动换几张码（约 10 分钟），之后等用户手动刷新。 */
        const val MAX_AUTO_REFRESH = 3
        /** 连续几次网络失败才算登录失败。 */
        const val MAX_POLL_FAILURES = 5
    }

    private fun renderQr(content: String): Bitmap {
        val size = 600
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
        val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}

private const val HOT_BATCHES = 8
