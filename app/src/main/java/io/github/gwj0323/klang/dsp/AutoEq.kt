package io.github.gwj0323.klang.dsp

enum class FilterType { Peaking, LowShelf, HighShelf }

data class EqFilterDef(val type: FilterType, val freq: Double, val gainDb: Double, val q: Double)

data class HeadphoneProfile(
    val id: String,
    val name: String,
    val category: String,
    val preampDb: Double,
    val description: String,
    val filters: List<EqFilterDef>,
)

/** 内置 AutoEq 耳机补偿预设，数据与 Windows 版 HeadphoneAutoEq 一致。 */
object AutoEq {
    private fun p(f: Double, g: Double, q: Double) = EqFilterDef(FilterType.Peaking, f, g, q)
    private fun ls(f: Double, g: Double, q: Double) = EqFilterDef(FilterType.LowShelf, f, g, q)
    private fun hs(f: Double, g: Double, q: Double) = EqFilterDef(FilterType.HighShelf, f, g, q)

    val profiles: List<HeadphoneProfile> = listOf(
        HeadphoneProfile("bypass", "不使用", "直通", 0.0, "声音直接输出，不做耳机补偿。", emptyList()),
        HeadphoneProfile(
            "sony_wh1000xm5", "Sony WH-1000XM5", "头戴式", -5.5, "收敛 150~250Hz 过肥中低频，提亮中高频人声细节与泛音空气感。",
            listOf(p(75.0, -4.2, 0.70), p(210.0, -5.8, 1.10), p(1100.0, 2.8, 1.40), p(3200.0, 4.5, 1.60), p(6800.0, -3.2, 2.50), hs(10000.0, 3.0, 0.70)),
        ),
        HeadphoneProfile(
            "sony_wh1000xm4", "Sony WH-1000XM4", "头戴式", -5.9, "压制偏厚重的中低频混浊感，弥补 3kHz 人声区，通透度显著提升。",
            listOf(p(200.0, -6.2, 0.85), p(1200.0, 2.5, 1.50), p(3000.0, 4.8, 1.80), p(6500.0, -3.5, 3.00), hs(10000.0, 2.5, 0.70)),
        ),
        HeadphoneProfile(
            "airpods_pro_2", "Apple AirPods Pro 2", "真无线", -3.5, "平滑中高频衔接，改善 6kHz 齿音毛刺，增强声音纯净度与耐听感。",
            listOf(p(240.0, -1.8, 1.20), p(1300.0, 1.5, 1.80), p(3100.0, 2.8, 1.60), p(6000.0, -3.2, 2.50), hs(10000.0, 2.5, 0.70)),
        ),
        HeadphoneProfile(
            "airpods_max", "Apple AirPods Max", "头戴式", -4.2, "填补 3~4kHz 中频微陷，收束略微松散的极低频，声场层次更立体。",
            listOf(p(180.0, -2.2, 1.10), p(1400.0, 2.0, 1.40), p(3600.0, 3.8, 1.80), p(5800.0, -2.8, 2.80), hs(10000.0, 1.5, 0.70)),
        ),
        HeadphoneProfile(
            "sennheiser_hd600", "Sennheiser HD 600", "开放式", -5.0, "弥补开放式动圈 60Hz 以下极低频滚降，平顺高频，带来丰满大动态下潜。",
            listOf(ls(60.0, 5.5, 0.70), p(180.0, -1.5, 1.00), p(3200.0, -1.8, 2.20), p(5600.0, 1.5, 2.00), hs(11000.0, 2.0, 0.70)),
        ),
        HeadphoneProfile(
            "sennheiser_hd650", "Sennheiser HD 650", "开放式", -5.2, "补充次低频弹性与能量，微调中高频泛音，让人声更加温润通透。",
            listOf(ls(60.0, 5.8, 0.70), p(220.0, -1.8, 1.10), p(3400.0, -1.5, 2.00), p(6000.0, 2.2, 1.80), hs(10000.0, 2.5, 0.70)),
        ),
        HeadphoneProfile(
            "beyer_dt990", "Beyerdynamic DT 990 Pro", "开放式", -4.8, "精准消除拜雅 8.5kHz 齿音尖峰，消除听觉疲劳，声场开阔舒适。",
            listOf(ls(60.0, 3.0, 0.70), p(200.0, -2.0, 1.00), p(4200.0, 2.5, 1.50), p(8500.0, -6.8, 3.20), hs(12000.0, -2.0, 0.70)),
        ),
        HeadphoneProfile(
            "beyer_dt770", "Beyerdynamic DT 770 Pro", "头戴式", -4.8, "收束略肥的箱体低频，柔化 8.6kHz 刺耳高频，让中频人声更加饱满结实。",
            listOf(p(120.0, -3.5, 1.20), p(250.0, -2.8, 1.40), p(3800.0, 3.2, 1.60), p(8600.0, -5.5, 3.00), hs(11000.0, -1.8, 0.70)),
        ),
        HeadphoneProfile(
            "ath_m50x", "Audio-Technica ATH-M50x", "头戴式", -4.5, "减轻 150Hz 膨胀混浊感，平顺 9.5kHz 金属毛刺，还原母带监听真实本色。",
            listOf(p(150.0, -3.8, 1.20), p(400.0, 1.5, 1.80), p(3200.0, 2.8, 1.50), p(9500.0, -4.5, 2.50)),
        ),
    )

    fun byId(id: String): HeadphoneProfile = profiles.firstOrNull { it.id == id } ?: profiles.first()

    fun build(profile: HeadphoneProfile, fs: Double): List<Biquad> = profile.filters.map { d ->
        when (d.type) {
            FilterType.LowShelf -> Biquad().lowShelf(fs, d.freq, d.gainDb, d.q)
            FilterType.HighShelf -> Biquad().highShelf(fs, d.freq, d.gainDb, d.q)
            FilterType.Peaking -> Biquad().peaking(fs, d.freq, d.gainDb, d.q)
        }
    }
}
