package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MoeCleanupCatalogTest {
    private val llama = CleanupModels.all.filter { it.runner == "llama" }

    @Test fun `every llama model is pinned to a 40-hex revision and a 64-hex SHA-256 and says its size`() {
        assertEquals(4, llama.size)
        for (m in llama) {
            assertTrue(m.revision.matches(Regex("[0-9a-f]{40}")), m.id)
            assertTrue(m.sha256.matches(Regex("[0-9a-f]{64}")), m.id)
            assertTrue(m.file.endsWith(".gguf"), m.id)
            assertTrue(m.bytes > 1_000_000_000L, m.id)
        }
    }

    @Test fun `the MoE models say their total and active size, the dense one does not`() {
        assertEquals(3, llama.count { it.moe != null })
        assertEquals(null, CleanupModels.find("dense:qwen3-1.7b")!!.moe)
    }

    @Test fun `the RAM gate is the file size plus 2 GB`() {
        val lfm = CleanupModels.find("moe:lfm2-8b-a1b")!!
        val need = lfm.downloadMb + CleanupModel.LLAMA_RAM_MARGIN_MB
        assertFalse(lfm.offered(need - 1))
        assertTrue(lfm.offered(need))
        // The LiteRT models keep their own budget rule and are not gated here.
        assertTrue(CleanupModels.find("qwen3:0.6b")!!.offered(1024))
    }

    @Test fun `automatic choice never picks a llama model`() {
        for (ram in listOf(4096, 8192, 16384, 24576)) {
            assertEquals("litert", CleanupModels.pick(ram, "en").runner)
            assertEquals("litert", CleanupModels.pick(ram, "bn").runner)
        }
        val everything = CleanupModels.all.map { it.id }.toSet()
        assertEquals("litert", CleanupModels.pickInstalled(24576, "en", everything)!!.runner)
    }

    @Test fun `ids and files are unique`() {
        assertEquals(CleanupModels.all.size, CleanupModels.all.map { it.id }.toSet().size)
        assertEquals(CleanupModels.all.size, CleanupModels.all.map { it.file }.toSet().size)
    }
}
