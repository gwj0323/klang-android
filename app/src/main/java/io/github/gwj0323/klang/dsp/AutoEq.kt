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
        HeadphoneProfile("bypass", "不使用", "直通", 0.0, "不做耳机补偿", emptyList()),
        HeadphoneProfile(
            "sony_wh1000xm5", "Sony WH-1000XM5", "头戴式", -5.5, "压低 210Hz 附近，提升 1~3kHz 和 10kHz 以上",
            listOf(p(75.0, -4.2, 0.70), p(210.0, -5.8, 1.10), p(1100.0, 2.8, 1.40), p(3200.0, 4.5, 1.60), p(6800.0, -3.2, 2.50), hs(10000.0, 3.0, 0.70)),
        ),
        HeadphoneProfile(
            "sony_wh1000xm4", "Sony WH-1000XM4", "头戴式", -5.9, "压低 200Hz 附近，提升 3kHz 人声区",
            listOf(p(200.0, -6.2, 0.85), p(1200.0, 2.5, 1.50), p(3000.0, 4.8, 1.80), p(6500.0, -3.5, 3.00), hs(10000.0, 2.5, 0.70)),
        ),
        HeadphoneProfile(
            "airpods_pro_2", "Apple AirPods Pro 2", "真无线", -3.5, "压低 6kHz 齿音，略提升 3kHz 和高频",
            listOf(p(240.0, -1.8, 1.20), p(1300.0, 1.5, 1.80), p(3100.0, 2.8, 1.60), p(6000.0, -3.2, 2.50), hs(10000.0, 2.5, 0.70)),
        ),
        HeadphoneProfile(
            "airpods_max", "Apple AirPods Max", "头戴式", -4.2, "补 3~4kHz 的凹陷，压低 180Hz 和 5.8kHz",
            listOf(p(180.0, -2.2, 1.10), p(1400.0, 2.0, 1.40), p(3600.0, 3.8, 1.80), p(5800.0, -2.8, 2.80), hs(10000.0, 1.5, 0.70)),
        ),
        HeadphoneProfile(
            "sennheiser_hd600", "Sennheiser HD 600", "开放式", -5.0, "补 60Hz 以下的低频衰减，略提升高频",
            listOf(ls(60.0, 5.5, 0.70), p(180.0, -1.5, 1.00), p(3200.0, -1.8, 2.20), p(5600.0, 1.5, 2.00), hs(11000.0, 2.0, 0.70)),
        ),
        HeadphoneProfile(
            "sennheiser_hd650", "Sennheiser HD 650", "开放式", -5.2, "补 60Hz 以下低频，提升 6kHz 和 10kHz 以上",
            listOf(ls(60.0, 5.8, 0.70), p(220.0, -1.8, 1.10), p(3400.0, -1.5, 2.00), p(6000.0, 2.2, 1.80), hs(10000.0, 2.5, 0.70)),
        ),
        HeadphoneProfile(
            "beyer_dt990", "Beyerdynamic DT 990 Pro", "开放式", -4.8, "压低 8.5kHz 的尖峰，略补低频",
            listOf(ls(60.0, 3.0, 0.70), p(200.0, -2.0, 1.00), p(4200.0, 2.5, 1.50), p(8500.0, -6.8, 3.20), hs(12000.0, -2.0, 0.70)),
        ),
        HeadphoneProfile(
            "beyer_dt770", "Beyerdynamic DT 770 Pro", "头戴式", -4.8, "压低 120~250Hz 和 8.6kHz，提升 3.8kHz",
            listOf(p(120.0, -3.5, 1.20), p(250.0, -2.8, 1.40), p(3800.0, 3.2, 1.60), p(8600.0, -5.5, 3.00), hs(11000.0, -1.8, 0.70)),
        ),
        HeadphoneProfile(
            "ath_m50x", "Audio-Technica ATH-M50x", "头戴式", -4.5, "压低 150Hz 和 9.5kHz，提升 3.2kHz",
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
