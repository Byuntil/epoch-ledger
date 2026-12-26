package io.github.byuntil.epoch.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.math.BigInteger

// 기대값은 구현의 상수로 계산하지 않는다. 상수가 틀리면 테스트도 함께 틀리고 통과한다.
class MoneyTest {
    // 생성

    private val max = "9".repeat(38).toBigInteger()
    private val over = ("1" + "0".repeat(38)).toBigInteger()

    @Test
    fun `32 ETH를 손실 없이 담는다`() {
        val money = Money(Asset.ETH, "32000000000000000000".toBigInteger())
        assertEquals("32000000000000000000", money.amount.toString())
    }

    @Test
    fun `잔액은 0을 허용하고 전표 금액은 0을 거절한다`() {
        assertEquals(BigInteger.ZERO, Money(Asset.ETH, BigInteger.ZERO).amount)
        assertEquals(BigInteger.ONE, PositiveMoney(Asset.ETH, BigInteger.ONE).amount)

        assertThrows<IllegalArgumentException> { PositiveMoney(Asset.ETH, BigInteger.ZERO) }
    }

    @Test
    fun `잔액 0은 전표 금액으로 바꿀 수 없다`() {
        assertThrows<IllegalArgumentException> { Money(Asset.ETH, BigInteger.ZERO).toPositive() }
    }

    @Test
    fun `음수와 상한 이상은 거절한다`() {
        assertThrows<IllegalArgumentException> { Money(Asset.ETH, "-1".toBigInteger()) }
        assertThrows<IllegalArgumentException> { PositiveMoney(Asset.ETH, "-1".toBigInteger()) }
        assertThrows<IllegalArgumentException> { Money(Asset.ETH, over) }
        assertThrows<IllegalArgumentException> { PositiveMoney(Asset.ETH, over) }

        assertEquals(max, Money(Asset.ETH, max).amount)
        assertEquals(max, PositiveMoney(Asset.ETH, max).amount)
    }

    @Test
    fun `양수 잔액은 자산과 금액 그대로 전표 금액이 된다`() {
        assertEquals(positiveEth("10"), eth("10").toPositive())
        assertEquals(positiveKrw("10"), krw("10").toPositive())
    }

    // 문자열

    @Test
    fun `순수한 10진 정수 문자열만 허용한다`() {
        assertEquals("0".toBigInteger(), Money.parse(Asset.ETH, "0").amount)
        assertEquals("1".toBigInteger(), Money.parse(Asset.ETH, "1").amount)
        assertEquals(max, Money.parse(Asset.ETH, max.toString()).amount)
    }

    @Test
    fun `그 밖의 문자열은 고치지 않고 거절한다`() {
        val invalid = listOf(
            "1.5", "1.0", "1e18", "1E18", "+1", "-1", "-0",
            " 1", "1 ", "1\n", "1_000", "1,000", "", "abc", "0x10",
            "00", "007", "１２", "١٢", over.toString(), "9".repeat(10_000),
        )
        invalid.forEach { text ->
            assertThrows<IllegalArgumentException>("거절해야 하는 입력: '$text'") {
                Money.parse(Asset.ETH, text)
            }
        }
    }

    @Test
    fun `문자열을 바꿀 때 지정한 자산을 유지한다`() {
        assertEquals(eth("10"), Money.parse(Asset.ETH, "10"))
        assertEquals(krw("10"), Money.parse(Asset.KRW, "10"))
    }

    @Test
    fun `자릿수를 넘는 문자열은 변환하기 전에 거절한다`() {
        // 생성자의 상한 검사도 같은 예외를 던지므로, 형식 검사의 메시지인지 길이로 구분한다.
        listOf(over.toString(), "9".repeat(10_000)).forEach { text ->
            val message = assertThrows<IllegalArgumentException> { Money.parse(Asset.ETH, text) }.message.orEmpty()
            assertTrue(message.contains(text.length.toString()), "길이가 없는 메시지")
            assertFalse(message.contains(text), "입력 전체가 담긴 메시지")
        }
    }

    // 연산과 자산

    private fun eth(amount: String) = Money(Asset.ETH, amount.toBigInteger())
    private fun krw(amount: String) = Money(Asset.KRW, amount.toBigInteger())
    private fun positiveEth(amount: String) = PositiveMoney(Asset.ETH, amount.toBigInteger())
    private fun positiveKrw(amount: String) = PositiveMoney(Asset.KRW, amount.toBigInteger())

    @Test
    fun `1 wei도 잃지 않고 더하고 뺀다`() {
        val sum = eth("32000000000000000000") + eth("1")

        assertEquals(eth("32000000000000000001"), sum)
        assertEquals(eth("1"), sum - eth("32000000000000000000"))
    }

    @Test
    fun `결과가 상한에 닿으면 거절한다`() {
        val maxEth = Money(Asset.ETH, max)
        val maxPositiveEth = PositiveMoney(Asset.ETH, max)

        assertEquals(maxEth, maxEth + eth("0"))
        assertThrows<IllegalArgumentException> { maxEth + eth("1") }
        assertThrows<IllegalArgumentException> { maxPositiveEth + positiveEth("1") }
    }

    @Test
    fun `뺄셈 결과의 하한은 잔액과 전표가 다르다`() {
        assertEquals(eth("0"), eth("5") - eth("5"))
        assertThrows<IllegalArgumentException> { eth("5") - eth("6") }

        assertEquals(positiveEth("1"), positiveEth("6") - positiveEth("5"))
        assertThrows<IllegalArgumentException> { positiveEth("5") - positiveEth("5") }
        assertThrows<IllegalArgumentException> { positiveEth("5") - positiveEth("6") }
    }

    @Test
    fun `크기를 숫자로 비교한다`() {
        assertTrue(eth("9") < eth("10"))
        assertTrue(positiveEth("9") < positiveEth("10"))
    }

    @Test
    fun `다른 자산끼리는 연산과 비교를 거절한다`() {
        // 2 - 1은 범위 안이므로, 거절된다면 자산이 달라서다.
        assertThrows<IllegalArgumentException> { eth("2") + krw("1") }
        assertThrows<IllegalArgumentException> { eth("2") - krw("1") }
        assertThrows<IllegalArgumentException> { eth("2") < krw("1") }
        assertThrows<IllegalArgumentException> { eth("0") + krw("0") }
        assertThrows<IllegalArgumentException> { listOf(eth("2"), krw("1")).sorted() }
        assertThrows<IllegalArgumentException> { listOf(eth("2"), krw("1")).max() }

        assertThrows<IllegalArgumentException> { positiveEth("2") + positiveKrw("1") }
        assertThrows<IllegalArgumentException> { positiveEth("2") - positiveKrw("1") }
        assertThrows<IllegalArgumentException> { positiveEth("2") < positiveKrw("1") }
        assertThrows<IllegalArgumentException> { listOf(positiveEth("2"), positiveKrw("1")).sorted() }
        assertThrows<IllegalArgumentException> { listOf(positiveEth("2"), positiveKrw("1")).max() }
    }

    @Test
    fun `동등성은 자산까지 비교한다`() {
        assertNotEquals(eth("0"), krw("0"))
        assertEquals(eth("5"), eth("5"))
        assertEquals(eth("5").hashCode(), eth("5").hashCode())

        assertNotEquals(positiveEth("5"), positiveKrw("5"))
        assertEquals(positiveEth("5"), positiveEth("5"))
        assertEquals(positiveEth("5").hashCode(), positiveEth("5").hashCode())
    }
}
