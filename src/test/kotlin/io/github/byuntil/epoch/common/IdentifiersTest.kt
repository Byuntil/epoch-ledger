package io.github.byuntil.epoch.common

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class IdentifiersTest {
    @Test
    fun `음수 Epoch는 거절한다`() {
        assertThrows<IllegalArgumentException> { Epoch(-1) }
    }

    @Test
    fun `Epoch 0은 제네시스라서 허용한다`() {
        assertEquals(0L, Epoch(0).value)
    }

    @Test
    fun `음수 식별자는 거절한다`() {
        assertThrows<IllegalArgumentException> { MemberId(-1) }
        assertThrows<IllegalArgumentException> { PoolId(-1) }
    }

    @Test
    fun `식별자 0은 거절한다`() {
        assertThrows<IllegalArgumentException> { MemberId(0) }
        assertThrows<IllegalArgumentException> { PoolId(0) }
    }
}
