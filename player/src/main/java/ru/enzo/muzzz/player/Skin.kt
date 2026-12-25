package ru.enzo.muzzz.player

/** Own themes. cut = bevelled corner in dp; mono = terminal font; stripes = warning tape on top. */
data class Skin(
    val name: String, val background: Int, val panel: Int, val text: Int, val dim: Int, val accent: Int,
    val edge: Int, val cut: Int = 4, val mono: Boolean = false, val stripes: Boolean = false,
) {
    companion object {
        private fun c(v: Long) = v.toInt()
        val all = listOf(
            Skin("Пустошь", c(0xFF14110D), c(0xFF2A231A), c(0xFFE8DCC0), c(0xFF9A8A6A), c(0xFFE8A317),
                edge = c(0xFF7A4A22), cut = 12, mono = true, stripes = true),
            Skin("Техно-панк", c(0xFF07080F), c(0xFF131528), c(0xFFDDF8FF), c(0xFF7D86B5), c(0xFF00E5FF),
                edge = c(0xFFFF2BD6), cut = 14, mono = true),
            Skin("Янтарь", c(0xFF15161A), c(0xFF23252B), c(0xFFECECEC), c(0xFF8D9099), c(0xFFFF9F1C),
                edge = c(0xFF3A3D45)),
            Skin("День", c(0xFFF4F4F1), c(0xFFFFFFFF), c(0xFF1C1D20), c(0xFF6B6E75), c(0xFF1565D8),
                edge = c(0xFFC9CBD1)),
        )
    }
}
