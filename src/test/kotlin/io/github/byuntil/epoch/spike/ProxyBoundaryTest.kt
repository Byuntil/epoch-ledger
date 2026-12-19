package io.github.byuntil.epoch.spike

import io.github.byuntil.epoch.PostgresTestConfiguration
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** 쓰기 없이 트랜잭션 활성 여부만 보는 탐침. */
@Component
class ProxyBoundaryProbe {
    @Transactional(readOnly = true)
    fun insideTransaction(): Boolean = TransactionSynchronizationManager.isActualTransactionActive()

    fun viaSelfCall(): Boolean = insideTransaction()

    /** 부모와 자식 스레드에서 본 활성 여부. */
    @Transactional(readOnly = true)
    fun parentAndChildThread(): Pair<Boolean, Boolean> {
        val child = CompletableFuture<Boolean>()
        Thread.ofPlatform().start { child.complete(TransactionSynchronizationManager.isActualTransactionActive()) }
        return TransactionSynchronizationManager.isActualTransactionActive() to child.get(5, TimeUnit.SECONDS)
    }
}

@SpringBootTest
@Import(PostgresTestConfiguration::class)
class ProxyBoundaryTest @Autowired constructor(private val probe: ProxyBoundaryProbe) {
    @Test
    fun `외부 빈에서 호출하면 트랜잭션이 열린다`() = assertTrue(probe.insideTransaction())

    @Test
    fun `자기 호출은 프록시를 우회해 트랜잭션이 없다`() = assertFalse(probe.viaSelfCall())

    @Test
    fun `자식 스레드는 부모 트랜잭션을 이어받지 않는다`() {
        val (parent, child) = probe.parentAndChildThread()
        assertTrue(parent)
        assertFalse(child)
    }
}
