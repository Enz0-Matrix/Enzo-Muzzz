package ru.enzo.muzzz.player

/** Own colour themes. */
data class Skin(val name: String, val background: Int, val panel: Int, val text: Int, val dim: Int, val accent: Int) {
    companion object {
        private fun c(v: Long) = v.toInt()
        val all = listOf(
            Skin("Янтарь", c(0xFF15161A), c(0xFF23252B), c(0xFFECECEC), c(0xFF8D9099), c(0xFFFF9F1C)),
            Skin("Неон", c(0xFF0D0B1A), c(0xFF1C1833), c(0xFFF2EFFF), c(0xFF8F86B8), c(0xFF27E0C0)),
            Skin("Лес", c(0xFF101A14), c(0xFF1B2B21), c(0xFFE6F0E8), c(0xFF87A08E), c(0xFF9BD64A)),
            Skin("День", c(0xFFF4F4F1), c(0xFFFFFFFF), c(0xFF1C1D20), c(0xFF6B6E75), c(0xFF1565D8)),
        )
    }
}
