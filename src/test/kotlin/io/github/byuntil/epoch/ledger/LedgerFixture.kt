package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.AdminDatabase
import io.github.byuntil.epoch.PostgresTestConfiguration.Companion.APP_USER
import io.github.byuntil.epoch.common.Asset
import io.github.byuntil.epoch.common.PositiveMoney
import io.github.byuntil.epoch.schema.SchemaFixture
import java.math.BigInteger
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 비교할 때 전표와 계정은 전체 행을, 잔액은 금액과 버전을 본다. */
data class LedgerState(val accounts: List<String>, val balances: Map<Long, String>, val journals: List<String>)

/** 관리자 연결로 데이터를 준비하고 커밋된 결과를 읽는다. 원장 제품 코드를 쓰지 않는다. */
class LedgerFixture(private val admin: AdminDatabase) {
    val db = SchemaFixture(admin.jdbc)

    fun reset() {
        admin.jdbc.sql("TRUNCATE journal, balance, account, pool, member RESTART IDENTITY CASCADE").update()
    }

    fun account(
        kind: AccountKind,
        member: Long? = null,
        pool: Long? = null,
        wei: BigInteger = BigInteger.ZERO,
        network: String = "SIM",
        asset: String = "ETH",
    ): AccountId {
        val owner = when {
            pool != null && member != null -> "POOL:$pool:USER:$member"
            pool != null -> "POOL:$pool"
            member != null -> "USER:$member"
            else -> "HOUSE"
        }
        val side = if (kind.name.startsWith("ASSET_") || kind.name.startsWith("EXPENSE_")) "DEBIT" else "CREDIT"
        val id = db.account(kind.name, side, owner, member, pool, network, asset)
        db.balance(id, wei.toString())
        return AccountId(id)
    }

    fun state() = LedgerState(
        accounts = rows("SELECT a::text FROM account a ORDER BY id"),
        balances = admin.jdbc.sql("SELECT account_id, amount, version FROM balance")
            .query { row, _ -> row.getLong(1) to "${row.getBigDecimal(2).toPlainString()} v${row.getLong(3)}" }
            .list().toMap(),
        journals = rows("SELECT j::text FROM journal j ORDER BY id"),
    )

    private fun rows(sql: String): List<String> = admin.jdbc.sql(sql).query { row, _ -> row.getString(1) }.list()

    /** [first] 행을 관리자 연결이 잠근 채 [whileLocked]를 실행한다. */
    fun <T> holdingBalanceLock(first: AccountId, whileLocked: (tryLock: (AccountId) -> Boolean) -> T): T =
        admin.inTransaction { connection ->
            fun lock(id: AccountId, suffix: String) =
                connection.createStatement().use {
                    it.executeQuery("SELECT 1 FROM balance WHERE account_id = ${id.value} FOR UPDATE $suffix").use { rows ->
                        rows.next()
                    }
                }
            check(lock(first, ""))
            whileLocked { lock(it, "SKIP LOCKED") }
        }

    /** [requests]가 모두 DB 잠금을 기다릴 때까지 기다린다. 먼저 끝난 요청이 있으면 그 결과로 실패한다. */
    fun awaitBlocked(requests: List<CompletableFuture<*>>) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS)
        while (System.nanoTime() < deadline) {
            val blocked = admin.jdbc.sql(
                "SELECT count(*) FROM pg_stat_activity WHERE usename = :user AND wait_event_type = 'Lock'",
            ).param("user", APP_USER).query(Int::class.java).single()
            if (blocked >= requests.size) return
            requests.forEach { failIfDone(it, "잠금을 기다리지 않고 끝났다") }
            Thread.sleep(10)
        }
        throw AssertionError("잠금을 기다리는 연결이 ${requests.size}개가 되지 않았다")
    }

    companion object {
        const val TIMEOUT_SECONDS = 10L
        val OCCURRED_AT: Instant = Instant.parse("2026-12-28T00:00:00Z")

        fun eth(amount: Long): BigInteger = BigInteger.valueOf(amount) * BigInteger.TEN.pow(18)

        fun money(wei: BigInteger, asset: Asset = Asset.ETH) = PositiveMoney(asset, wei)

        fun <T> async(block: () -> T): CompletableFuture<T> {
            val result = CompletableFuture<T>()
            Thread.ofPlatform().daemon().start {
                try {
                    result.complete(block())
                } catch (e: Throwable) {
                    result.completeExceptionally(e)
                }
            }
            return result
        }

        fun <T> CompletableFuture<T>.await(): T = get(TIMEOUT_SECONDS, TimeUnit.SECONDS)

        fun failIfDone(request: CompletableFuture<*>, message: String) {
            if (request.isDone) throw AssertionError("$message: ${request.await()}")
        }
    }
}

/** 한 스레드를 정해진 지점에서 멈춰 두고 다른 스레드가 먼저 진행하게 한다. */
class Pause {
    private val reached = CountDownLatch(1)
    private val released = CountDownLatch(1)

    fun stopHere() {
        reached.countDown()
        check(released.await(LedgerFixture.TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "재개 신호가 오지 않았다" }
    }

    /** [request]가 정지 지점에 올 때까지 기다린다. */
    fun awaitReached(request: CompletableFuture<*>) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(LedgerFixture.TIMEOUT_SECONDS)
        while (!reached.await(10, TimeUnit.MILLISECONDS)) {
            LedgerFixture.failIfDone(request, "정지 지점을 지나지 않고 끝났다")
            if (System.nanoTime() > deadline) throw AssertionError("정지 지점에 오지 않았다")
        }
    }

    fun release() = released.countDown()
}
