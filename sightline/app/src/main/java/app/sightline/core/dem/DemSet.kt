package app.sightline.core.dem

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.Inflater
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

interface ElevationSource {
    fun sample(latitude: Double, longitude: Double): Double?
    fun covers(latitude: Double, longitude: Double): Boolean
    fun sourceLabel(latitude: Double, longitude: Double): String
}

/**
 * Single SLDEM01 grid tile (16-bit signed integer metres, South-to-North rows, West-to-East cols).
 */
class DemTile(
    val rows: Int,
    val cols: Int,
    val minLat: Double,
    val minLon: Double,
    val dLat: Double,
    val dLon: Double,
    private val data: ShortArray,
    val label: String = "SRTM",
) {
    val maxLat: Double = minLat + (rows - 1) * dLat
    val maxLon: Double = minLon + (cols - 1) * dLon
    val resolutionM: Double = dLat * 111_320.0

    fun contains(lat: Double, lon: Double): Boolean =
        lat >= minLat && lat <= maxLat && lon >= minLon && lon <= maxLon

    /**
     * Bilinear elevation interpolation with graceful handling of SRTM VOID (-32768) pixels:
     * if 1-3 corner samples are valid, averages the valid corners weighted by proximity instead
     * of failing the whole cell. Returns null only if all 4 corners are void.
     */
    fun sample(lat: Double, lon: Double): Double? {
        if (rows < 2 || cols < 2 || !contains(lat, lon)) return null
        val rf = (lat - minLat) / dLat
        val cf = (lon - minLon) / dLon
        val r0 = floor(rf).toInt().coerceIn(0, rows - 2)
        val c0 = floor(cf).toInt().coerceIn(0, cols - 2)
        val fr = (rf - r0).coerceIn(0.0, 1.0)
        val fc = (cf - c0).coerceIn(0.0, 1.0)

        val v00 = data[r0 * cols + c0].toInt()
        val v01 = data[r0 * cols + (c0 + 1)].toInt()
        val v10 = data[(r0 + 1) * cols + c0].toInt()
        val v11 = data[(r0 + 1) * cols + (c0 + 1)].toInt()

        val w00 = (1.0 - fr) * (1.0 - fc)
        val w01 = (1.0 - fr) * fc
        val w10 = fr * (1.0 - fc)
        val w11 = fr * fc

        var sum = 0.0
        var weight = 0.0
        if (v00 != VOID) { sum += v00 * w00; weight += w00 }
        if (v01 != VOID) { sum += v01 * w01; weight += w01 }
        if (v10 != VOID) { sum += v10 * w10; weight += w10 }
        if (v11 != VOID) { sum += v11 * w11; weight += w11 }

        if (weight <= 1e-6) return null
        return sum / weight
    }

    companion object {
        const val VOID = -32768
    }
}

/**
 * Decoded AWS Mapzen Terrarium Web-Mercator elevation tile (256x256 float metres).
 * Enables worldwide offline terrain coverage outside the bundled Central Kerala pack!
 */
class TerrariumTile(
    val zoom: Int,
    val tileX: Int,
    val tileY: Int,
    private val elevations: FloatArray,
) {
    val size: Int = 256
    private val n: Double = (1 shl zoom).toDouble()

    fun contains(lat: Double, lon: Double): Boolean {
        if (lat < -85.05 || lat > 85.05) return false
        val maxIdx = (1 shl zoom) - 1
        val x = ((lon + 180.0) / 360.0) * n
        val latRad = Math.toRadians(lat)
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n
        return floor(x).toInt().coerceIn(0, maxIdx) == tileX && floor(y).toInt().coerceIn(0, maxIdx) == tileY
    }

    fun sample(lat: Double, lon: Double): Double? {
        if (!contains(lat, lon)) return null
        val xTile = ((lon + 180.0) / 360.0) * n
        val latRad = Math.toRadians(lat)
        val yTile = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n
        val px = ((xTile - tileX) * (size - 1)).coerceIn(0.0, (size - 1).toDouble())
        val py = ((yTile - tileY) * (size - 1)).coerceIn(0.0, (size - 1).toDouble())
        val x0 = floor(px).toInt().coerceIn(0, size - 2)
        val y0 = floor(py).toInt().coerceIn(0, size - 2)
        val fx = px - x0
        val fy = py - y0

        val v00 = elevations[y0 * size + x0].toDouble()
        val v01 = elevations[y0 * size + (x0 + 1)].toDouble()
        val v10 = elevations[(y0 + 1) * size + x0].toDouble()
        val v11 = elevations[(y0 + 1) * size + (x0 + 1)].toDouble()
        if (!v00.isFinite() || !v01.isFinite() || !v10.isFinite() || !v11.isFinite()) return null
        val top = v00 + (v01 - v00) * fx
        val bot = v10 + (v11 - v10) * fx
        return top + (bot - top) * fy
    }

    companion object {
        /** Decode Terrarium RGB pixel into metres: (R * 256 + G + B / 256) - 32768. */
        fun decodeRgb(r: Int, g: Int, b: Int): Float =
            (r * 256f + g.toFloat() + b / 256f) - 32768f

        fun latLonToTile(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
            val n = (1 shl zoom).toDouble()
            val clampedLat = lat.coerceIn(-85.05, 85.05)
            val latRad = Math.toRadians(clampedLat)
            val tx = floor(((lon + 180.0) / 360.0) * n).toInt().coerceIn(0, (1 shl zoom) - 1)
            val ty = floor((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n).toInt().coerceIn(0, (1 shl zoom) - 1)
            return tx to ty
        }

        fun tileToLatLonBounds(tx: Int, ty: Int, zoom: Int): DoubleArray {
            val n = (1 shl zoom).toDouble()
            val minLon = tx / n * 360.0 - 180.0
            val maxLon = (tx + 1) / n * 360.0 - 180.0
            val maxLat = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * ty / n))))
            val minLat = Math.toDegrees(atan(sinh(PI * (1.0 - 2.0 * (ty + 1) / n))))
            return doubleArrayOf(minLat, minLon, maxLat, maxLon)
        }
    }
}

/**
 * Composite elevation source combining bundled SLDEM01 tiles (sorted finest-resolution first)
 * AND dynamically cached worldwide Terrarium tiles.
 *
 * FIXES the v1.0.2 VOID bug: if a high-res tile returns null (SRTM void), DemSet falls through
 * to subsequent tiles instead of aborting early with null!
 */
class DemSet(initialTiles: List<DemTile> = emptyList()) : ElevationSource {
    private val sldemTiles: List<DemTile> = initialTiles.sortedBy { it.resolutionM }
    private val terrariumOrder = java.util.concurrent.ConcurrentLinkedQueue<Long>()
    private val terrariumIndex = java.util.concurrent.ConcurrentHashMap<Long, TerrariumTile>()

    fun addTerrariumTile(tile: TerrariumTile) {
        val key = tileKey(tile.zoom, tile.tileX, tile.tileY)
        if (terrariumIndex.putIfAbsent(key, tile) == null) {
            terrariumOrder.add(key)
            while (terrariumIndex.size > MAX_IN_MEMORY_TERRARIUM_TILES) {
                val oldest = terrariumOrder.poll() ?: break
                terrariumIndex.remove(oldest)
            }
        }
    }

    fun hasTerrariumTile(zoom: Int, tx: Int, ty: Int): Boolean =
        terrariumIndex.containsKey(tileKey(zoom, tx, ty))

    fun terrariumTileCount(): Int = terrariumIndex.size
    fun sldemTileCount(): Int = sldemTiles.size

    override fun sample(latitude: Double, longitude: Double): Double? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        // 1. Check bundled high-precision SLDEM tiles first, falling through on VOID
        for (tile in sldemTiles) {
            if (tile.contains(latitude, longitude)) {
                val value = tile.sample(latitude, longitude)
                if (value != null && value.isFinite()) return value
            }
        }
        // 2. Check cached worldwide Terrarium tiles (highest zoom first: 12, 11, 10)
        if (terrariumIndex.isNotEmpty()) {
            for (z in TERRARIUM_ZOOMS) {
                val (tx, ty) = TerrariumTile.latLonToTile(latitude, longitude, z)
                val tile = terrariumIndex[tileKey(z, tx, ty)]
                if (tile != null) {
                    val value = tile.sample(latitude, longitude)
                    if (value != null && value.isFinite()) return value
                }
            }
        }
        return null
    }

    override fun covers(latitude: Double, longitude: Double): Boolean = sample(latitude, longitude) != null

    override fun sourceLabel(latitude: Double, longitude: Double): String {
        for (tile in sldemTiles) {
            if (tile.contains(latitude, longitude) && tile.sample(latitude, longitude) != null) {
                return if (tile.resolutionM <= 45.0) "SRTM 30 m (offline)" else "SRTM 90 m (offline)"
            }
        }
        if (terrariumIndex.isNotEmpty()) {
            for (z in TERRARIUM_ZOOMS) {
                val (tx, ty) = TerrariumTile.latLonToTile(latitude, longitude, z)
                if (terrariumIndex.containsKey(tileKey(z, tx, ty))) {
                    return "Terrarium DEM z$z (cached)"
                }
            }
        }
        return "No DEM loaded"
    }

    companion object {
        private const val MAX_IN_MEMORY_TERRARIUM_TILES = 128
        private val TERRARIUM_ZOOMS = intArrayOf(12, 11, 10, 9, 8)

        private fun tileKey(z: Int, x: Int, y: Int): Long =
            (z.toLong() shl 40) or ((x.toLong() and 0xFFFFFL) shl 20) or (y.toLong() and 0xFFFFFL)

        /** Parse Sightline's SLDEM01 binary format cleanly and safely. */
        fun fromSldemStream(input: InputStream): DemSet {
            val raw = input.readBytes()
            return fromSldemBytes(raw)
        }

        fun fromSldemBytes(raw: ByteArray): DemSet {
            require(raw.size >= 12) { "SLDEM file too small" }
            val magic = String(raw, 0, 7, Charsets.US_ASCII)
            require(magic == "SLDEM01") { "Invalid SLDEM magic: $magic" }

            val header = ByteBuffer.wrap(raw, 8, 4).order(ByteOrder.LITTLE_ENDIAN)
            val version = header.short.toInt() and 0xFFFF
            val tileCount = header.short.toInt() and 0xFFFF
            require(version == 1) { "Unsupported SLDEM version: $version" }

            var offset = 12
            val tiles = ArrayList<DemTile>(tileCount)
            for (t in 0 until tileCount) {
                require(offset + 44 <= raw.size) { "Truncated SLDEM tile header at index $t" }
                val bb = ByteBuffer.wrap(raw, offset, 44).order(ByteOrder.LITTLE_ENDIAN)
                val cols = bb.int
                val rows = bb.int
                val minLat = bb.double
                val minLon = bb.double
                val dLat = bb.double
                val dLon = bb.double
                val compLen = bb.int
                offset += 44

                require(rows > 1 && cols > 1 && compLen > 0 && offset + compLen <= raw.size) {
                    "Invalid SLDEM tile $t bounds"
                }
                val expectedBytes = rows * cols * 2
                val uncompressed = inflateZlib(raw, offset, compLen, expectedBytes)
                offset += compLen

                val shorts = ShortArray(rows * cols)
                ByteBuffer.wrap(uncompressed).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
                val label = if (dLat * 111_320.0 <= 45.0) "SRTM 30 m" else "SRTM 90 m"
                tiles += DemTile(rows, cols, minLat, minLon, dLat, dLon, shorts, label)
            }
            return DemSet(tiles)
        }

        private fun inflateZlib(src: ByteArray, offset: Int, length: Int, expectedSize: Int): ByteArray {
            val inflater = Inflater()
            try {
                inflater.setInput(src, offset, length)
                val out = ByteArrayOutputStream(expectedSize)
                val buf = ByteArray(16_384)
                while (!inflater.finished()) {
                    val count = inflater.inflate(buf)
                    if (count == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        out.write(buf, 0, count)
                    }
                }
                return out.toByteArray()
            } finally {
                inflater.end()
            }
        }
    }
}
