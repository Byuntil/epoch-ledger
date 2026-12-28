package io.github.byuntil.epoch.ledger

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** DB 권한은 앱 안의 모듈을 구분하지 못하므로 소스에서 확인한다. */
class LedgerBoundaryTest {
    private val root = File("src/main/kotlin/io/github/byuntil/epoch")
    private val sources = root.walk().filter { it.extension == "kt" }.associate { it.relativeTo(root).path to it.readText() }

    @Test
    fun `D1 원장 테이블에 쓰는 SQL은 원장 패키지에만 있다`() {
        val write = Regex("""(INSERT\s+INTO|UPDATE|DELETE\s+FROM|TRUNCATE)\s+(account|balance|journal)\b""", RegexOption.IGNORE_CASE)
        val writers = sources.filterValues { write.containsMatchIn(it) }.keys

        assertTrue(writers.isNotEmpty())
        assertEquals(emptyList<String>(), writers.filterNot { it.startsWith("ledger/") || it.startsWith("ledger\\") })
    }

    @Test
    fun `D6 재생기는 원장 전기 패키지를 가져오지 않는다`() {
        val replay = sources.filterKeys { it.startsWith("ledger${File.separator}replay") }

        assertEquals(2, replay.size)
        for ((path, text) in replay) {
            val imports = text.lines().filter { it.startsWith("import io.github.byuntil.epoch.ledger") }
            assertEquals(emptyList<String>(), imports, path)
        }
    }
}
