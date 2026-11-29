package app.puzyr.capture

/** Pencere tutamacı bırakılınca: olduğu boyda kalsın, tam ekran olsun ya da gizlensin (baloncuğa). */
enum class PanelMove { KEEP, FULL, HIDE }

/** Bu hızın (dp/sn) üstü "fırlatma" sayılır. */
private const val FLING = 1000f
/** Pencere ekranın bu oranından aşağı çekilirse gizlenir. */
private const val MIN_FRACTION = 0.15f
/** Sürüklerken inilebilen en küçük boy (ekran oranı). */
const val PANEL_MIN = 0.1f

/** [fraction]: bırakıldığı andaki pencere boyu (ekran oranı); [velocity]: dp/sn, yukarı negatif. */
fun panelRelease(fraction: Float, velocity: Float): PanelMove = when {
    velocity <= -FLING -> PanelMove.FULL
    velocity >= FLING -> PanelMove.HIDE
    fraction < MIN_FRACTION -> PanelMove.HIDE
    else -> PanelMove.KEEP
}
