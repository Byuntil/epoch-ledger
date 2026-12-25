package io.github.byuntil.epoch.schema

import io.github.byuntil.epoch.PostgresTestConfiguration
import io.github.byuntil.epoch.schema.SchemaFixture.Companion.MAX_WEI
import io.github.byuntil.epoch.schema.SchemaFixture.Companion.OVER_MAX_WEI
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal

/** M1-2 A15~A17: 정정 스키마가 중복 정정과 잘못된 차액을 DB에서 거절하는지 확인한다. */
@SpringBootTest
@Import(PostgresTestConfiguration::class)
@Transactional
class AdjustmentSchemaTest @Autowired constructor(jdbc: JdbcClient) {
    private val db = SchemaFixture(jdbc)

    @Test
    fun `A15 허용된 해제 상태와 0 이상 버전만 받는다`() {
        val pool = db.pool()
        for (status in listOf("NOT_NEEDED", "PENDING_RECON", "RELEASED", "HOLD")) {
            db.adjustment(pool, releaseStatus = status, expectedRunVersion = 0)
        }
        db.adjustment(pool, expectedRunVersion = 7)

        db.assertRejected("fk_settlement_adjustment_pool") { db.adjustment(-1) }
        db.assertRejected("ck_settlement_adjustment_release_status") { db.adjustment(pool, releaseStatus = "DONE") }
        db.assertRejected("ck_settlement_adjustment_expected_run_version") { db.adjustment(pool, expectedRunVersion = -1) }
    }

    @Test
    fun `A16 불일치 하나에는 정정 하나만 연결되고 NULL은 여러 건 허용된다`() {
        val pool = db.pool()
        repeat(2) { db.adjustment(pool, discrepancyId = null) }
        db.adjustment(pool, discrepancyId = 10)
        db.adjustment(pool, discrepancyId = 11)

        db.assertRejected("uq_settlement_adjustment_discrepancy") { db.adjustment(db.pool(), discrepancyId = 10) }
    }

    @Test
    fun `A17 차액은 0이 아닌 부호 있는 정수다`() {
        val adjustment = db.adjustment(db.pool())
        for (allowed in listOf("1", "-1", MAX_WEI, "-$MAX_WEI")) {
            val member = db.member()
            db.adjustmentItem(adjustment, member, allowed)
            assertEquals(
                BigDecimal(allowed),
                db.amount("SELECT delta_amount FROM adjustment_item WHERE member_id = :id", member),
            )
        }
        val member = db.member()
        db.assertRejected("ck_adjustment_item_delta_nonzero") { db.adjustmentItem(adjustment, member, "0") }
        for (rejected in listOf(OVER_MAX_WEI, "-$OVER_MAX_WEI", "1.5", "-0.5", "NaN", "-Infinity")) {
            db.assertRejected("ck_signed_money_wei", "차액 $rejected") { db.adjustmentItem(adjustment, member, rejected) }
        }
    }

    @Test
    fun `A17 정정 항목은 고객당 하나이고 존재하는 정정과 고객만 참조한다`() {
        val adjustment = db.adjustment(db.pool())
        val member = db.member()
        db.adjustmentItem(adjustment, member, "1")

        db.assertRejected("pk_adjustment_item") { db.adjustmentItem(adjustment, member, "2") }
        db.assertRejected("fk_adjustment_item_adjustment") { db.adjustmentItem(-1, member, "1") }
        db.assertRejected("fk_adjustment_item_member") { db.adjustmentItem(adjustment, -1, "1") }
    }

    @Test
    fun `A17 전표는 같은 역할로 한 번만 연결되고 한 항목의 두 전표는 서로 다르다`() {
        val wallet = db.wallet()
        val capital = db.capital()
        val (reversal, replacement, unused) = List(3) { db.journal(wallet, capital) }
        val adjustment = db.adjustment(db.pool())
        db.adjustmentItem(adjustment, db.member(), "1", reversal, replacement)
        db.adjustmentItem(adjustment, db.member(), "1", newJournalId = unused)

        val member = db.member()
        db.assertRejected("fk_adjustment_item_reversal_journal") { db.adjustmentItem(adjustment, member, "1", -1, null) }
        db.assertRejected("fk_adjustment_item_new_journal") { db.adjustmentItem(adjustment, member, "1", null, -1) }
        db.assertRejected("ck_adjustment_item_distinct_journals") {
            val journal = db.journal(wallet, capital)
            db.adjustmentItem(adjustment, member, "1", journal, journal)
        }
        db.assertRejected("uq_adjustment_item_reversal_journal") {
            db.adjustmentItem(adjustment, member, "1", reversal, null)
        }
        db.assertRejected("uq_adjustment_item_new_journal") {
            db.adjustmentItem(adjustment, member, "1", null, replacement)
        }
    }
}
