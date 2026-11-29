package app.puzyr.ocr

import app.puzyr.ocr.TextFinder.OrderMode

/** Görüntü pikseli. */
data class Pt(val x: Int, val y: Int)

enum class RegionKind { BOX, FREE }

/** Sayfada seçilmiş bir alan: dikdörtgen ya da parmakla çizilmiş kapalı şekil. */
data class Region(
    val id: Int,
    val kind: RegionKind,
    val box: PageText.Box,
    val path: List<Pt> = emptyList(),
    val ru: String = "",
    val confidence: Int = 0,
) {
    /** FREE: kapalı çokgenin içi (tek-çift kuralı); BOX: kutunun içi. */
    fun contains(x: Int, y: Int): Boolean {
        if (x < box.l || x >= box.r || y < box.t || y >= box.b) return false
        if (kind == RegionKind.BOX) return true
        var inside = false
        var j = path.size - 1
        for (i in path.indices) {
            val a = path[i]; val b = path[j]
            if ((a.y > y) != (b.y > y) && x < (b.x - a.x).toDouble() * (y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        return inside
    }
}

object Regions {
    /** Bundan küçük kenarlı çizim (dokunma, karalama) alan sayılmaz. */
    const val MIN_SIDE = 24

    fun box(id: Int, a: Pt, b: Pt, imgW: Int, imgH: Int): Region? {
        val p = clamp(a, imgW, imgH); val q = clamp(b, imgW, imgH)
        val r = PageText.Box(minOf(p.x, q.x), minOf(p.y, q.y), maxOf(p.x, q.x), maxOf(p.y, q.y))
        return if (r.w < MIN_SIDE || r.h < MIN_SIDE) null else Region(id, RegionKind.BOX, r)
    }

    fun free(id: Int, pts: List<Pt>, imgW: Int, imgH: Int): Region? {
        if (pts.size < 3) return null
        val c = pts.map { clamp(it, imgW, imgH) }
        val r = PageText.Box(c.minOf { it.x }, c.minOf { it.y }, c.maxOf { it.x }, c.maxOf { it.y })
        return if (r.w < MIN_SIDE || r.h < MIN_SIDE) null else Region(id, RegionKind.FREE, r, c)
    }

    /** Dokunulan noktadaki alan; üst üste binenlerde en küçüğü. */
    fun hit(list: List<Region>, x: Int, y: Int): Region? =
        list.filter { it.contains(x, y) }.minByOrNull { it.box.w.toLong() * it.box.h }

    /** Okuma sırası. MANUAL: numara verilenler, veriliş sırasıyla. */
    fun order(list: List<Region>, mode: OrderMode, manual: List<Int>): List<Region> = when (mode) {
        OrderMode.MANUAL -> manual.mapNotNull { id -> list.firstOrNull { it.id == id } }
        else -> rows(list, mode == OrderMode.AUTO_RTL) { it.box }
    }

    /** Satır satır yukarıdan aşağı; satır içinde soldan sağa ya da sağdan sola. */
    fun <T> rows(items: List<T>, rtl: Boolean, box: (T) -> PageText.Box): List<T> {
        val rows = mutableListOf<MutableList<T>>()
        for (it in items.sortedBy { box(it).t }) {
            val head = rows.lastOrNull()?.first()?.let(box)
            if (head != null && box(it).t < (head.t + head.b) / 2) rows.last().add(it) else rows.add(mutableListOf(it))
        }
        return rows.flatMap { r -> if (rtl) r.sortedByDescending { box(it).r } else r.sortedBy { box(it).l } }
    }

    private fun clamp(p: Pt, w: Int, h: Int) = Pt(p.x.coerceIn(0, w), p.y.coerceIn(0, h))
}

/** Seçim durumu: alanlar ve elle verilen numaraların sırası. */
data class Selection(val regions: List<Region> = emptyList(), val manual: List<Int> = emptyList()) {
    fun add(r: Region) = Selection(regions + r, manual + r.id)
    fun remove(id: Int) = Selection(regions.filter { it.id != id }, manual - id)
    /** Sıradaki numarayı ver ya da geri al. */
    fun toggle(id: Int) = copy(manual = if (id in manual) manual - id else manual + id)
    /** Son eklenen alanı kaldırır. */
    fun undo() = regions.lastOrNull()?.let { remove(it.id) } ?: this
    fun nextId() = (regions.maxOfOrNull { it.id } ?: 0) + 1
}
