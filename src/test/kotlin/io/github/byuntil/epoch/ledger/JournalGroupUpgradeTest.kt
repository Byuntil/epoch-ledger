package io.github.byuntil.epoch.ledger

import io.github.byuntil.epoch.AdminDatabase
import io.github.byuntil.epoch.common.Network
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.OCCURRED_AT
import io.github.byuntil.epoch.ledger.LedgerFixture.Companion.money
import io.github.byuntil.epoch.schema.SchemaFixture
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.postgresql.PostgreSQLContainer
import java.math.BigInteger

@SpringBootTest
@Import(LedgerTestConfiguration::class)
class JournalGroupUpgradeTest @Autowired constructor(
    private val admin: AdminDatabase,
    private val postgres: PostgreSQLContainer,
) {
    @Test
    fun `A9 A13 전표가 있는 V2 DB를 올려도 새 전표는 기존 묶음 번호를 쓰지 않는다`() {
        val dataSource = emptyDatabase("group_upgrade")
        Flyway.configure().dataSource(dataSource).target("2").load().migrate()
        val jdbc = JdbcClient.create(dataSource)
        val db = SchemaFixture(jdbc)
        val wallet = db.wallet()
        val capital = db.capital()
        db.balance(wallet, "10")
        db.balance(capital, "10")
        val original = db.journal(wallet, capital, "5")
        val latest = db.journal(wallet, capital, "5")
        jdbc.sql("UPDATE journal SET group_id = 41 WHERE id = :id").param("id", latest).update()

        Flyway.configure().dataSource(dataSource).load().migrate()

        val service = LedgerPostingService(LedgerRepository(jdbc))
        service.post(
            PostCommand(
                Network.SIM, "new", JournalKind.CAPITAL, AccountId(wallet), AccountId(capital), money(BigInteger.ONE),
                OCCURRED_AT, "test",
            ),
        )
        service.reverse(ReverseCommand(Network.SIM, "rev", JournalId(original), OCCURRED_AT, "test"))
        assertEquals(
            listOf(1L, 41L, 42L, 43L),
            jdbc.sql("SELECT group_id FROM journal ORDER BY id").query(Long::class.java).list(),
        )
    }

    private fun emptyDatabase(name: String): DriverManagerDataSource {
        admin.jdbc.sql("CREATE DATABASE $name").update()
        val url = postgres.jdbcUrl.replace("/${postgres.databaseName}", "/$name")
        return DriverManagerDataSource(url, postgres.username, postgres.password)
    }
}
