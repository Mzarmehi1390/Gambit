package com.gambit.chess.gl

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One draw call worth of geometry: position (3), normal (3) and colour (4) per vertex,
 * with 16 bit indices. Plain arrays, so the shape code never touches OpenGL and can be
 * tested on the JVM.
 */
class MeshData(val vertices: FloatArray, val indices: ShortArray) {
    val vertexCount: Int get() = vertices.size / FLOATS

    companion object {
        const val FLOATS = 10
    }
}

/** Builds the meshes the 3D board draws: lattices, sweeps, rings and flat shapes. */
class MeshBuilder {

    private val verts = ArrayList<Float>()
    private val indices = ArrayList<Short>()

    val vertexCount: Int get() = verts.size / MeshData.FLOATS

    fun build(): MeshData = MeshData(verts.toFloatArray(), indices.toShortArray())

    fun vertex(
        x: Float,
        y: Float,
        z: Float,
        nx: Float,
        ny: Float,
        nz: Float,
        color: FloatArray
    ): Int {
        verts.add(x)
        verts.add(y)
        verts.add(z)
        verts.add(nx)
        verts.add(ny)
        verts.add(nz)
        verts.add(color[0])
        verts.add(color[1])
        verts.add(color[2])
        verts.add(color[3])
        return vertexCount - 1
    }

    fun triangle(a: Int, b: Int, c: Int) {
        indices.add(a.toShort())
        indices.add(b.toShort())
        indices.add(c.toShort())
    }

    fun quadIndices(a: Int, b: Int, c: Int, d: Int) {
        triangle(a, b, c)
        triangle(a, c, d)
    }

    /** A flat four point face; its normal comes from its own corners. */
    fun quad(p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray, color: FloatArray) {
        val n = normal(p0, p1, p2)
        val a = vertex(p0[0], p0[1], p0[2], n[0], n[1], n[2], color)
        val b = vertex(p1[0], p1[1], p1[2], n[0], n[1], n[2], color)
        val c = vertex(p2[0], p2[1], p2[2], n[0], n[1], n[2], color)
        val d = vertex(p3[0], p3[1], p3[2], n[0], n[1], n[2], color)
        quadIndices(a, b, c, d)
    }

    /** An axis-aligned box, optionally turned around the Y axis for details like merlons. */
    fun box(
        cx: Float,
        cy: Float,
        cz: Float,
        hx: Float,
        hy: Float,
        hz: Float,
        color: FloatArray,
        yawDeg: Float = 0f
    ) {
        val yaw = Math.toRadians(yawDeg.toDouble()).toFloat()
        val cs = cos(yaw)
        val sn = sin(yaw)
        fun corner(x: Float, y: Float, z: Float): FloatArray =
            floatArrayOf(cx + x * cs + z * sn, y, cz - x * sn + z * cs)

        val x0 = -hx
        val x1 = hx
        val y0 = cy - hy
        val y1 = cy + hy
        val z0 = -hz
        val z1 = hz
        quad(corner(x0, y0, z1), corner(x1, y0, z1), corner(x1, y1, z1), corner(x0, y1, z1), color)
        quad(corner(x1, y0, z0), corner(x0, y0, z0), corner(x0, y1, z0), corner(x1, y1, z0), color)
        quad(corner(x1, y0, z1), corner(x1, y0, z0), corner(x1, y1, z0), corner(x1, y1, z1), color)
        quad(corner(x0, y0, z0), corner(x0, y0, z1), corner(x0, y1, z1), corner(x0, y1, z0), color)
        quad(corner(x0, y1, z1), corner(x1, y1, z1), corner(x1, y1, z0), corner(x0, y1, z0), color)
        quad(corner(x0, y0, z0), corner(x1, y0, z0), corner(x1, y0, z1), corner(x0, y0, z1), color)
    }

    /**
     * A surface of revolution around the Y axis. The profile is a list of (radius, height)
     * pairs from the bottom of the piece to the top; normals come from the profile tangent,
     * so the turned shape shades smoothly like the object it represents.
     */
    fun lathe(profile: FloatArray, segments: Int, color: FloatArray) {
        val points = profile.size / 2
        if (points < 2 || segments < 3) return

        val nr = FloatArray(points)
        val ny = FloatArray(points)
        for (i in 0 until points) {
            val i0 = if (i > 0) i - 1 else 0
            val i1 = if (i < points - 1) i + 1 else points - 1
            val dr = profile[i1 * 2] - profile[i0 * 2]
            val dy = profile[i1 * 2 + 1] - profile[i0 * 2 + 1]
            val len = sqrt(dr * dr + dy * dy)
            if (len < 1e-6f) {
                nr[i] = 1f
                ny[i] = 0f
            } else {
                nr[i] = dy / len
                ny[i] = -dr / len
            }
        }

        val start = vertexCount
        val ring = segments + 1
        for (i in 0 until points) {
            val radius = profile[i * 2]
            val y = profile[i * 2 + 1]
            // Grooves and the foot of a profile are baked a little darker, like the
            // carved shadow of a real turned piece, so the silhouette reads clearly.
            val i0 = if (i > 0) i - 1 else 0
            val i1 = if (i < points - 1) i + 1 else points - 1
            val expected = (profile[i0 * 2] + profile[i1 * 2]) * 0.5f
            val factor = when {
                y < 0.001f -> 0.82f
                radius < expected - 0.012f -> 0.68f
                else -> 1f
            }
            val c = if (factor == 1f) color else floatArrayOf(
                color[0] * factor,
                color[1] * factor,
                color[2] * factor,
                color[3]
            )
            for (j in 0..segments) {
                val angle = TWO_PI * j / segments
                val cs = cos(angle)
                val sn = sin(angle)
                vertex(radius * cs, y, radius * sn, nr[i] * cs, ny[i], nr[i] * sn, c)
            }
        }

        for (i in 0 until points - 1) {
            for (j in 0 until segments) {
                val a = start + i * ring + j
                val b = a + ring
                quadIndices(a, b, b + 1, a + 1)
            }
        }
    }

    /**
     * A tube swept along a spine in the Z-Y plane, with an elliptical cross section that
     * changes radius from point to point. The knight's neck and head are built from this.
     * Forward is -Z, so white pieces face the black side and a half turn fixes the rest.
     */
    fun sweep(spine: FloatArray, radii: FloatArray, segments: Int, color: FloatArray) {
        val points = radii.size
        if (points < 2 || segments < 3) return
        if (spine.size < points * 2) return

        val nz = FloatArray(points)
        val ny = FloatArray(points)
        val tz = FloatArray(points)
        val ty = FloatArray(points)
        for (i in 0 until points) {
            val i0 = if (i > 0) i - 1 else 0
            val i1 = if (i < points - 1) i + 1 else points - 1
            val dz = spine[i1 * 2] - spine[i0 * 2]
            val dy = spine[i1 * 2 + 1] - spine[i0 * 2 + 1]
            val len = sqrt(dz * dz + dy * dy)
            if (len < 1e-6f) {
                tz[i] = 0f
                ty[i] = 1f
                nz[i] = 1f
                ny[i] = 0f
            } else {
                tz[i] = dz / len
                ty[i] = dy / len
                nz[i] = dy / len
                ny[i] = -dz / len
            }
        }

        val start = vertexCount
        val ring = segments + 1
        for (i in 0 until points) {
            val radius = if (radii[i] < 1e-4f) 1e-4f else radii[i]
            val narrow = radius * NARROW
            val z = spine[i * 2]
            val y = spine[i * 2 + 1]
            val i0 = if (i > 0) i - 1 else 0
            val i1 = if (i < points - 1) i + 1 else points - 1
            val expected = (radii[i0] + radii[i1]) * 0.5f
            val factor = when {
                i == 0 -> 0.78f
                radius < expected * 0.86f -> 0.70f
                else -> 1f
            }
            val c = if (factor == 1f) color else floatArrayOf(
                color[0] * factor,
                color[1] * factor,
                color[2] * factor,
                color[3]
            )
            for (j in 0..segments) {
                val angle = TWO_PI * j / segments
                val cs = cos(angle)
                val sn = sin(angle)
                val px = narrow * sn
                val pz = z + nz[i] * radius * cs
                val py = y + ny[i] * radius * cs
                val ax = sn / narrow
                val ay = ny[i] * cs / radius
                val az = nz[i] * cs / radius
                val len = sqrt(ax * ax + ay * ay + az * az)
                if (len > 1e-6f) {
                    vertex(px, py, pz, ax / len, ay / len, az / len, c)
                } else {
                    vertex(px, py, pz, 0f, 0f, 1f, c)
                }
            }
        }

        for (i in 0 until points - 1) {
            for (j in 0 until segments) {
                val a = start + i * ring + j
                val b = a + ring
                quadIndices(a, b, b + 1, a + 1)
            }
        }

        // Close both ends so the tube is a solid volume, not an open shell.
        cap(start, segments, spine[0], spine[1], -tz[0], -ty[0], color)
        val last = points - 1
        val lastStart = start + last * ring
        cap(lastStart, segments, spine[last * 2], spine[last * 2 + 1], tz[last], ty[last], color)
    }

    private fun cap(
        ringStart: Int,
        segments: Int,
        z: Float,
        y: Float,
        nz: Float,
        ny: Float,
        color: FloatArray
    ) {
        val center = vertex(0f, y, z, 0f, ny, nz, color)
        for (j in 0 until segments) {
            val a = ringStart + j
            val b = ringStart + j + 1
            if (ny >= 0f) triangle(center, a, b) else triangle(center, b, a)
        }
    }

    /** An ellipsoid centred anywhere: crown balls, beads and the knight's eyes. */
    fun sphere(
        cx: Float,
        cy: Float,
        cz: Float,
        rx: Float,
        ry: Float,
        rz: Float,
        color: FloatArray,
        segments: Int = 16,
        rings: Int = 10
    ) {
        if (rx <= 0f || ry <= 0f || rz <= 0f || segments < 3 || rings < 2) return
        val start = vertexCount
        val row = segments + 1
        val pi = Math.PI.toFloat()
        for (r in 0..rings) {
            val phi = pi * r / rings
            val sp = sin(phi)
            val cp = cos(phi)
            for (j in 0..segments) {
                val theta = TWO_PI * j / segments
                val st = sin(theta)
                val ct = cos(theta)
                val x = cx + rx * sp * ct
                val y = cy + ry * cp
                val z = cz + rz * sp * st
                var nx = sp * ct / rx
                var ny = cp / ry
                var nz = sp * st / rz
                val len = sqrt(nx * nx + ny * ny + nz * nz)
                if (len > 1e-6f) {
                    nx /= len
                    ny /= len
                    nz /= len
                } else {
                    nx = 0f
                    ny = if (cp >= 0f) 1f else -1f
                    nz = 0f
                }
                vertex(x, y, z, nx, ny, nz, color)
            }
        }
        for (r in 0 until rings) {
            for (j in 0 until segments) {
                val a = start + r * row + j
                val b = a + row
                quadIndices(a, a + 1, b + 1, b)
            }
        }
    }

    /** A small upright cone: the knight's pointed ears and other sharp details. */
    fun cone(
        cx: Float,
        baseY: Float,
        cz: Float,
        radius: Float,
        height: Float,
        color: FloatArray,
        segments: Int = 12
    ) {
        if (radius <= 0f || height <= 0f || segments < 3) return
        for (j in 0 until segments) {
            val a0 = TWO_PI * j / segments
            val a1 = TWO_PI * (j + 1) / segments
            val c0 = cos(a0)
            val s0 = sin(a0)
            val c1 = cos(a1)
            val s1 = sin(a1)
            var n0x = c0 * height
            var n0y = radius
            var n0z = s0 * height
            var n1x = c1 * height
            var n1y = radius
            var n1z = s1 * height
            val l0 = sqrt(n0x * n0x + n0y * n0y + n0z * n0z)
            val l1 = sqrt(n1x * n1x + n1y * n1y + n1z * n1z)
            n0x /= l0
            n0y /= l0
            n0z /= l0
            n1x /= l1
            n1y /= l1
            n1z /= l1
            var ntx = n0x + n1x
            var nty = n0y + n1y
            var ntz = n0z + n1z
            val lt = sqrt(ntx * ntx + nty * nty + ntz * ntz)
            if (lt > 1e-6f) {
                ntx /= lt
                nty /= lt
                ntz /= lt
            } else {
                ntx = 0f
                nty = 1f
                ntz = 0f
            }
            val b0 = vertex(cx + radius * c0, baseY, cz + radius * s0, n0x, n0y, n0z, color)
            val tip = vertex(cx, baseY + height, cz, ntx, nty, ntz, color)
            val b1 = vertex(cx + radius * c1, baseY, cz + radius * s1, n1x, n1y, n1z, color)
            triangle(b0, b1, tip)
        }
        val center = vertex(cx, baseY, cz, 0f, -1f, 0f, color)
        val first = vertexCount
        for (j in 0..segments) {
            val a = TWO_PI * j / segments
            vertex(cx + radius * cos(a), baseY, cz + radius * sin(a), 0f, -1f, 0f, color)
        }
        for (j in 0 until segments) {
            triangle(center, first + j + 1, first + j)
        }
    }

    /** A horizontal disc at height [y], facing up: the legal move marker. */
    fun disc(radius: Float, y: Float, color: FloatArray, segments: Int = 20) {
        val center = vertex(0f, y, 0f, 0f, 1f, 0f, color)
        val first = vertexCount
        for (j in 0..segments) {
            val angle = TWO_PI * j / segments
            vertex(radius * cos(angle), y, radius * sin(angle), 0f, 1f, 0f, color)
        }
        for (j in 0 until segments) {
            triangle(center, first + j, first + j + 1)
        }
    }

    /** A flat ring at height [y], facing up: the marker for a capture target. */
    fun ring(inner: Float, outer: Float, y: Float, color: FloatArray, segments: Int = 24) {
        val first = vertexCount
        for (j in 0..segments) {
            val angle = TWO_PI * j / segments
            val cs = cos(angle)
            val sn = sin(angle)
            vertex(outer * cs, y, outer * sn, 0f, 1f, 0f, color)
            vertex(inner * cs, y, inner * sn, 0f, 1f, 0f, color)
        }
        for (j in 0 until segments) {
            val a = first + j * 2
            quadIndices(a, a + 2, a + 3, a + 1)
        }
    }

    private fun normal(a: FloatArray, b: FloatArray, c: FloatArray): FloatArray {
        val ux = b[0] - a[0]
        val uy = b[1] - a[1]
        val uz = b[2] - a[2]
        val vx = c[0] - a[0]
        val vy = c[1] - a[1]
        val vz = c[2] - a[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len < 1e-6f) return floatArrayOf(0f, 1f, 0f)
        nx /= len
        ny /= len
        nz /= len
        return floatArrayOf(nx, ny, nz)
    }

    companion object {
        private const val TWO_PI = 6.2831855f
        private const val NARROW = 0.78f
    }
}
