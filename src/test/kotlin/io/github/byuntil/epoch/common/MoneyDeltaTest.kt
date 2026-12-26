package io.github.byuntil.epoch.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

// 잔액 자리에 차액을 넣는 실수는 타입이 달라 컴파일되지 않으므로 테스트하지 않는다.
class MoneyDeltaTest {
    private val max = "9".repeat(38)
    private val over = "1" + "0".repeat(38)

    private fun delta(amount: String) = MoneyDelta(Asset.ETH, amount.toBigInteger())

    @Test
    fun `0이 아닌 양수와 음수를 허용한다`() {
        listOf("1", "-1", max, "-$max").forEach { text ->
            assertEquals(text, delta(text).amount.toString())
        }
    }

    @Test
    fun `0과 상한 이상의 절댓값은 거절한다`() {
        listOf("0", over, "-$over").forEach { text ->
            assertThrows<IllegalArgumentException>("거절해야 하는 값: $text") { delta(text) }
        }
    }

    @Test
    fun `부호 있는 정수 문자열만 허용한다`() {
        listOf("1", "-1", "120", "-120", max, "-$max").forEach { text ->
            val parsed = MoneyDelta.parse(Asset.KRW, text)
            assertEquals(Asset.KRW, parsed.asset)
            assertEquals(text, parsed.amount.toString())
        }
    }

    @Test
    fun `그 밖의 문자열은 고치지 않고 거절한다`() {
        val invalid = listOf(
            "0", "-0", "+1", "--1", "-", "", "1.5", "-1.5", "1e18", "007", "-007",
            " -1", "-1 ", "- 1", "-1\n", "-1_000", "abc", "-１２", over, "-$over",
        )
        invalid.forEach { text ->
            assertThrows<IllegalArgumentException>("거절해야 하는 입력: '$text'") {
                MoneyDelta.parse(Asset.ETH, text)
            }
        }
    }

    @Test
    fun `자릿수를 넘는 문자열은 변환하기 전에 거절한다`() {
        // 생성자의 상한 검사도 같은 예외를 던지므로, 형식 검사의 메시지인지 길이로 구분한다.
        listOf(over, "-$over", "-" + "9".repeat(10_000)).forEach { text ->
            val message = assertThrows<IllegalArgumentException> { MoneyDelta.parse(Asset.ETH, text) }.message.orEmpty()
            assertTrue(message.contains(text.length.toString()), "길이가 없는 메시지")
            assertFalse(message.contains(text), "입력 전체가 담긴 메시지")
        }
    }
}
