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
import io.github.gwj0323.klang.model.CloudPlaylist
import io.github.gwj0323.klang.model.Song
import io.github.gwj0323.klang.model.SongSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
)

data class QrUi(
    val source: SongSource,
    val mode: String,
    val image: Bitmap? = null,
    val state: QrState = QrState.Waiting,
    val message: String = "",
    val loading: Boolean = true,
)

/** 云端：账号、首页推荐与歌单、搜索、歌单详情、扫码登录。 */
@androidx.annotation.OptIn(UnstableApi::class)
class CloudViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app.graph
    val netease = g.netease
    val qq = g.qq

    val neteaseAccount = netease.account
    val qqAccount = qq.account

    private val _home = MutableStateFlow(HomeState())
    val home: StateFlow<HomeState> = _home.asStateFlow()

    init {
        viewModelScope.launch { neteaseAccount.collectLatest { loadNeteaseHome() } }
        viewModelScope.launch { qqAccount.collectLatest { loadQqHome() } }
    }

    fun refreshHome() {
        loadNeteaseHome()
        loadQqHome()
    }

    private fun loadNeteaseHome() {
        if (!netease.isLoggedIn) {
            _home.update { it.copy(neteaseDaily = Load.Idle, neteasePlaylists = Load.Idle) }
            return
        }
        _home.update { it.copy(neteaseDaily = Load.Loading, neteasePlaylists = Load.Loading) }
        viewModelScope.launch {
            val r = load { netease.dailyRecommend() }
            _home.update { it.copy(neteaseDaily = r) }
        }
        viewModelScope.launch {
            val r = load { netease.userPlaylists() }
            _home.update { it.copy(neteasePlaylists = r) }
        }
    }

    private fun loadQqHome() {
        if (!qq.isLoggedIn) {
            _home.update { it.copy(qqRadar = Load.Idle, qqPlaylists = Load.Idle) }
            return
        }
        _home.update { it.copy(qqRadar = Load.Loading, qqPlaylists = Load.Loading) }
        viewModelScope.launch {
            val r = load { qq.radarRecommend() }
            _home.update { it.copy(qqRadar = r) }
        }
        viewModelScope.launch {
            val r = load { qq.userPlaylists() }
            _home.update { it.copy(qqPlaylists = r) }
        }
    }

    private suspend fun <T> load(block: suspend () -> T): Load<T> =
        runCatching { block() }.fold({ Load.Done(it) }, { Load.Failed(it.message ?: "网络错误") })

    // ---------------- 歌单详情 ----------------

    private val playlistCache = HashMap<String, List<Song>>()
    private val _playlist = MutableStateFlow<Load<List<Song>>>(Load.Idle)
    val playlist: StateFlow<Load<List<Song>>> = _playlist.asStateFlow()

    fun openPlaylist(p: CloudPlaylist) {
        val key = "${p.source.key}:${p.id}"
        playlistCache[key]?.let {
            _playlist.value = Load.Done(it)
            return
        }
        _playlist.value = Load.Loading
        viewModelScope.launch {
            val r = load {
                when (p.source) {
                    SongSource.NETEASE -> netease.playlistTracks(p.id)
                    SongSource.QQ -> qq.playlistTracks(p.id)
                    SongSource.LOCAL -> emptyList()
                }
            }
            if (r is Load.Done) playlistCache[key] = r.value
            _playlist.value = r
        }
    }

    // ---------------- 搜索 ----------------

    private val _searchSource = MutableStateFlow(SongSource.NETEASE)
    val searchSource: StateFlow<SongSource> = _searchSource.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResults = MutableStateFlow<Load<List<Song>>>(Load.Idle)
    val searchResults: StateFlow<Load<List<Song>>> = _searchResults.asStateFlow()
    private var searchJob: Job? = null

    fun setSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setSearchSource(s: SongSource) {
        _searchSource.value = s
        if (_searchQuery.value.isNotBlank()) search()
    }

    fun search() {
        val q = _searchQuery.value.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        _searchResults.value = Load.Loading
        searchJob = viewModelScope.launch {
            _searchResults.value = load {
                when (_searchSource.value) {
                    SongSource.NETEASE -> netease.search(q)
                    SongSource.QQ -> qq.search(q)
                    SongSource.LOCAL -> g.localLibrary.queryTracks().filter {
                        it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
                    }
                }
            }
        }
    }

    // ---------------- 扫码登录 ----------------

    private val _qr = MutableStateFlow<QrUi?>(null)
    val qr: StateFlow<QrUi?> = _qr.asStateFlow()
    private var qrJob: Job? = null

    /** source = 网易云 / QQ 音乐；mode：QQ 音乐用 "wx" / "qq"。 */
    fun startQr(source: SongSource, mode: String = "app") {
        qrJob?.cancel()
        _qr.value = QrUi(source, mode)
        qrJob = viewModelScope.launch {
            val code: QrCode? = runCatching {
                if (source == SongSource.NETEASE) netease.createQr() else qq.createQr(mode)
            }.getOrNull()
            if (code == null) {
                _qr.value = QrUi(source, mode, state = QrState.Error, message = "获取二维码失败，请检查网络", loading = false)
                return@launch
            }
            val bmp = withContext(Dispatchers.Default) {
                code.image?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: code.content?.let(::renderQr)
            }
            _qr.value = QrUi(source, mode, bmp, QrState.Waiting, loading = false)
            while (isActive) {
                // 微信是长轮询（服务端会挂起），其余每 2 秒查一次
                if (!(source == SongSource.QQ && mode == "wx")) delay(2000)
                val r = if (source == SongSource.NETEASE) netease.pollQr(code.key) else qq.pollQr(code.key)
                _qr.update { it?.copy(state = r.state, message = r.message) }
                if (r.state == QrState.Success || r.state == QrState.Expired || r.state == QrState.Error) break
            }
        }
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
            SongSource.LOCAL -> Unit
        }
    }

    private fun renderQr(content: String): Bitmap {
        val size = 600
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
        val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}
