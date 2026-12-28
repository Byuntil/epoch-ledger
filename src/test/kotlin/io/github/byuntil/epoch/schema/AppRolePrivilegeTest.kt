package io.github.byuntil.epoch.schema

import io.github.byuntil.epoch.AdminDatabase
import io.github.byuntil.epoch.AppRoleTestConfiguration
import io.github.byuntil.epoch.PostgresTestConfiguration.Companion.APP_USER
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.dao.DataAccessException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.transaction.annotation.Transactional

@SpringBootTest
@Import(AppRoleTestConfiguration::class)
@Transactional
class AppRolePrivilegeTest @Autowired constructor(
    private val app: JdbcClient,
    private val admin: AdminDatabase,
) {
    private val db = SchemaFixture(app)
    private val adminDb = SchemaFixture(admin.jdbc)

    @Test
    fun `A1 앱은 비슈퍼유저 실행 계정으로 연결하고 관리자 권한을 상속받지 않는다`() {
        assertEquals(APP_USER, app.sql("SELECT current_user").query(String::class.java).single())

        val elevated = admin.jdbc.sql(
            """
            SELECT rolsuper OR rolcreaterole OR rolcreatedb OR rolreplication OR rolbypassrls OR rolinherit
            FROM pg_roles WHERE rolname = :role
            """,
        ).param("role", APP_USER).query(Boolean::class.java).single()
        assertEquals(false, elevated)

        assertEquals(
            0,
            count("SELECT count(*) FROM pg_auth_members WHERE member = CAST(:role AS regrole)"),
            "다른 role의 구성원이 아니어야 한다",
        )
        assertEquals(0, count("SELECT count(*) FROM pg_class WHERE relowner = CAST(:role AS regrole)"), "소유한 객체")
    }

    @Test
    fun `A1 실행 계정의 테이블 권한은 정해진 목록과 정확히 같다`() {
        val granted = admin.jdbc.sql(
            """
            SELECT c.relname || ':' || p.privilege
            FROM pg_class c
            CROSS JOIN unnest(ARRAY['SELECT', 'INSERT', 'UPDATE', 'DELETE', 'TRUNCATE', 'REFERENCES', 'TRIGGER'])
                AS p(privilege)
            WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r'
                AND has_table_privilege(:role, c.oid, p.privilege)
            """,
        ).param("role", APP_USER).query(String::class.java).list().toSet()

        assertEquals(
            setOf(
                "account:SELECT", "account:INSERT",
                "balance:SELECT", "balance:INSERT", "balance:UPDATE",
                "journal:SELECT", "journal:INSERT",
                "member:SELECT", "pool:SELECT",
            ),
            granted,
        )
    }

    @Test
    fun `A1 실행 계정으로 계정 개설부터 전표 기록과 잔액 갱신까지 할 수 있다`() {
        val wallet = db.wallet()
        val capital = db.capital()
        db.balance(wallet, "0")
        db.balance(capital, "0")
        val groupId = app.sql("SELECT nextval('journal_group_id_seq')").query(Long::class.java).single()
        val journal = db.journal(wallet, capital, "1")

        val updated = app.sql("UPDATE balance SET amount = amount + 1, version = version + 1 WHERE account_id IN (:ids)")
            .param("ids", listOf(wallet, capital)).update()

        assertEquals(2, updated)
        assertTrue(groupId > 0)
        assertEquals(1, db.amount("SELECT amount FROM journal WHERE id = :id", journal).toInt())
        assertEquals(1, db.amount("SELECT amount FROM balance WHERE account_id = :id", wallet).toInt())
    }

    @Test
    fun `A2 실행 계정은 전표와 계정을 고치거나 지울 수 없고 정정 테이블에 쓸 수 없다`() {
        val pool = adminDb.pool()
        val member = adminDb.member()
        val forbidden = listOf(
            "UPDATE journal SET source_ref = 'tampered'",
            "DELETE FROM journal",
            "TRUNCATE journal CASCADE",
            "UPDATE account SET owner_key = 'HOUSE'",
            "DELETE FROM account",
            "TRUNCATE account CASCADE",
            "DELETE FROM balance",
            "TRUNCATE balance",
            "UPDATE settlement_adjustment SET reason = 'x'",
            "DELETE FROM settlement_adjustment",
            "UPDATE adjustment_item SET delta_amount = 1",
            "DELETE FROM adjustment_item",
        )
        for (statement in forbidden) assertDenied(statement) { app.sql(statement).update() }
        assertDenied("INSERT settlement_adjustment") { db.adjustment(pool) }
        assertDenied("INSERT adjustment_item") { db.adjustmentItem(1, member, "1") }
    }

    private fun count(sql: String): Int = admin.jdbc.sql(sql).param("role", APP_USER).query(Int::class.java).single()

    private fun assertDenied(description: String, action: () -> Unit) {
        val failure = db.attempt { assertThrows(DataAccessException::class.java, { action() }, description) }
        assertEquals("42501", SchemaFixture.sqlFailure(failure).sqlState, description)
    }
}
