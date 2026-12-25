package ru.enzo.muzzz.player

/** Own themes. cut = bevelled corner in dp; mono = terminal font; stripes = warning tape on top. */
data class Skin(
    val name: String, val background: Int, val panel: Int, val text: Int, val dim: Int, val accent: Int,
    val edge: Int, val cut: Int = 4, val mono: Boolean = false, val stripes: Boolean = false, val serif: Boolean = false,
) {
    companion object {
        private fun c(v: Long) = v.toInt()
        val all = listOf(
            Skin("Пустошь", c(0xFF14110D), c(0xFF2A231A), c(0xFFE8DCC0), c(0xFF9A8A6A), c(0xFFE8A317),
                edge = c(0xFF7A4A22), cut = 12, mono = true, stripes = true),
            Skin("Техно-панк", c(0xFF07080F), c(0xFF131528), c(0xFFDDF8FF), c(0xFF7D86B5), c(0xFF00E5FF),
                edge = c(0xFFFF2BD6), cut = 14, mono = true),
            Skin("Киберпанк", c(0xFF0B0014), c(0xFF1E0A33), c(0xFFFFF36B), c(0xFFB58CE0), c(0xFFFF2E88),
                edge = c(0xFF00F0FF), cut = 18, mono = true, stripes = true),
            Skin("Стимпанк", c(0xFF1D120A), c(0xFF3B2616), c(0xFFF3E3C3), c(0xFFB89B72), c(0xFFE0A458),
                edge = c(0xFFB5743A), cut = 8, stripes = true, serif = true),
            Skin("Дизельпанк", c(0xFF14171A), c(0xFF262C31), c(0xFFD8D5CB), c(0xFF8A9096), c(0xFFD9482B),
                edge = c(0xFF5F6B73), cut = 2, mono = true, stripes = true),
            Skin("Солярпанк", c(0xFFF2F6E4), c(0xFFFFFDF3), c(0xFF1F3B2C), c(0xFF5E7A64), c(0xFF1E8E5A),
                edge = c(0xFFE7B730), cut = 20, serif = true),
            Skin("Биопанк", c(0xFF06120C), c(0xFF10271B), c(0xFFD7FFE0), c(0xFF6FA882), c(0xFF8CFF3A),
                edge = c(0xFF7B3FA0), cut = 16),
            Skin("Янтарь", c(0xFF15161A), c(0xFF23252B), c(0xFFECECEC), c(0xFF8D9099), c(0xFFFF9F1C),
                edge = c(0xFF3A3D45)),
            Skin("День", c(0xFFF4F4F1), c(0xFFFFFFFF), c(0xFF1C1D20), c(0xFF6B6E75), c(0xFF1565D8),
                edge = c(0xFFC9CBD1)),
        )
    }
}
