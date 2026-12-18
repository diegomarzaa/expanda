package dev.diego.expanda.engine

import dev.diego.expanda.data.MatchOptions
import dev.diego.expanda.data.MatchTrigger
import dev.diego.expanda.data.TextMatch
import dev.diego.expanda.data.TriggerActivation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime

/**
 * Reproducible micro-benchmarks at 100, 1,000, and 10,000 snippets measuring index rebuild,
 * keystroke lookup latency, expansion rendering, and heap delta.
 */
class EngineBenchmarkTest {
    private val engine = ExpansionEngine()
    private val renderer = TemplateRenderer()

    @Test
    fun `benchmark index rebuild, keystroke matching, expansion, and memory at 100 1k and 10k snippets`() {
        val sizes = listOf(100, 1_000, 10_000)
        val results = sizes.map { size -> runScaleBenchmark(size) }

        results.forEach { metric ->
            println(
                "BENCHMARK_METRIC scale=${metric.size} " +
                    "rebuildMs=${metric.rebuildMs} " +
                    "avgKeystrokeUs=${metric.avgKeystrokeUs} " +
                    "p99KeystrokeUs=${metric.p99KeystrokeUs} " +
                    "expandHitUs=${metric.expandHitUs} " +
                    "heapDeltaKb=${metric.heapDeltaKb}",
            )
            // Generous CI safety ceiling verifying O(L_max) lookup avoids linear blowup at 10k snippets.
            assertTrue("Avg keystroke lookup too slow at ${metric.size}: ${metric.avgKeystrokeUs}us", metric.avgKeystrokeUs < 500)
            assertTrue("Index build took too long at ${metric.size}: ${metric.rebuildMs}ms", metric.rebuildMs < 5_000)
        }
    }

    private fun runScaleBenchmark(count: Int): BenchmarkMetric {
        val snippets = (1..count).map { i ->
            TextMatch(
                id = i.toLong(),
                triggers = listOf(MatchTrigger(":snip_$i")),
                replacements = listOf("Expansion value number $i for benchmark"),
                options = MatchOptions(activation = TriggerActivation.IMMEDIATE),
            )
        }

        System.gc()
        val beforeHeap = usedHeapBytes()
        lateinit var index: MatchIndex
        val rebuildNs = measureNanoTime {
            index = MatchIndex(snippets)
        }
        val afterHeap = usedHeapBytes()
        assertEquals(count, index.literalTriggerCount)

        // Warmup JIT
        repeat(500) { n ->
            val buf = "typing normal words around :snip_${(n % count) + 1}"
            engine.findMatch(buf, buf.length, index, "com.example.app")
        }

        val keystrokeSamples = LongArray(2_000)
        val buffers = Array(2_000) { i ->
            if (i % 10 == 0) "hello :snip_${(i % count) + 1}" else "ordinary prose message number $i without trigger"
        }
        for (i in 0 until 2_000) {
            val buf = buffers[i]
            keystrokeSamples[i] = measureNanoTime {
                engine.findMatch(buf, buf.length, index, "com.example.app")
            }
        }
        keystrokeSamples.sort()
        val avgKeystrokeUs = keystrokeSamples.average().toLong() / 1_000
        val p99KeystrokeUs = keystrokeSamples[(keystrokeSamples.size * 0.99).toInt()] / 1_000

        val hitBuffer = "hello :snip_$count"
        val expandNs = measureNanoTime {
            repeat(500) {
                val found = engine.findMatch(hitBuffer, hitBuffer.length, index, "com.example.app")!!
                val rendered = renderer.render(found.match, found)
                engine.applyMatch(hitBuffer, found, rendered)
            }
        } / 500

        return BenchmarkMetric(
            size = count,
            rebuildMs = rebuildNs / 1_000_000,
            avgKeystrokeUs = avgKeystrokeUs,
            p99KeystrokeUs = p99KeystrokeUs,
            expandHitUs = expandNs / 1_000,
            heapDeltaKb = ((afterHeap - beforeHeap).coerceAtLeast(0L)) / 1024L,
        )
    }

    private fun usedHeapBytes(): Long {
        val rt = Runtime.getRuntime()
        return rt.totalMemory() - rt.freeMemory()
    }

    private data class BenchmarkMetric(
        val size: Int,
        val rebuildMs: Long,
        val avgKeystrokeUs: Long,
        val p99KeystrokeUs: Long,
        val expandHitUs: Long,
        val heapDeltaKb: Long,
    )
}
