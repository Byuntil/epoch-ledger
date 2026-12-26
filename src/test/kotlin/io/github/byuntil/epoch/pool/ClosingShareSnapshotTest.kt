package io.github.byuntil.epoch.pool

import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.MemberId
import io.github.byuntil.epoch.common.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ClosingShareSnapshotTest {
    private val first = share(1, "12000000000000000000")
    private val second = share(2, "20000000000000000000")
    private val third = share(3, "1")
    private val expectedTotal = Money(Asset.ETH, "32000000000000000000".toBigInteger())

    private fun share(memberId: Long, amount: String, asset: Asset = Asset.ETH) =
        ShareEntry(MemberId(memberId), Money(asset, amount.toBigInteger()))

    private fun assertUnchanged(snapshot: ClosingShareSnapshot) {
        assertEquals(listOf(first, second), snapshot.entries)
        assertEquals(expectedTotal, snapshot.total)
    }

    @Test
    fun `원본에 추가하거나 삭제해도 그대로다`() {
        val original = mutableListOf(first, second)
        val snapshot = ClosingShareSnapshot(original)

        original.add(third)
        assertUnchanged(snapshot)

        original.clear()
        assertUnchanged(snapshot)
    }

    @Test
    fun `원본 항목을 교체하거나 순서를 뒤집어도 그대로다`() {
        val original = mutableListOf(first, second)
        val snapshot = ClosingShareSnapshot(original)

        original[0] = third
        assertUnchanged(snapshot)

        original[0] = first
        original.reverse()
        assertUnchanged(snapshot)
    }

    @Test
    fun `돌려준 목록을 캐스팅해도 스냅샷을 바꿀 수 없다`() {
        val snapshot = ClosingShareSnapshot(listOf(first, second))

        @Suppress("UNCHECKED_CAST")
        val casted = snapshot.entries as MutableList<ShareEntry>

        assertThrows<UnsupportedOperationException> { casted.add(third) }
        assertThrows<UnsupportedOperationException> { casted[0] = third }
        assertUnchanged(snapshot)
    }

    @Test
    fun `빈 목록은 거절한다`() {
        assertThrows<IllegalArgumentException> { ClosingShareSnapshot(emptyList()) }
    }

    @Test
    fun `같은 회원이 두 번 나오면 거절한다`() {
        val duplicate = share(1, "1")
        assertThrows<IllegalArgumentException> { ClosingShareSnapshot(listOf(first, second, duplicate)) }
    }

    @Test
    fun `자산이 섞이거나 합계가 상한에 닿으면 생성할 때 거절한다`() {
        val krw = share(2, "1", Asset.KRW)
        assertThrows<IllegalArgumentException> { ClosingShareSnapshot(listOf(first, krw)) }

        val max = share(1, "9".repeat(38))
        assertThrows<IllegalArgumentException> { ClosingShareSnapshot(listOf(max, share(2, "1"))) }
    }
}
