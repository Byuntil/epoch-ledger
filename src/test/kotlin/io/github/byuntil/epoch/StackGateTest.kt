package io.github.byuntil.epoch

import org.flywaydb.core.Flyway
import org.hibernate.Version
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootVersion
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.core.SpringVersion
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.orm.jpa.JpaTransactionManager
import org.springframework.transaction.PlatformTransactionManager

/** S01: 선정한 스택이 실제로 함께 뜨는지 확인한다. 버전 기대값은 docs/adr/01-jvm-stack.md의 표다. */
@SpringBootTest
@Import(PostgresTestConfiguration::class)
class StackGateTest @Autowired constructor(
    private val jdbcClient: JdbcClient,
    private val flyway: Flyway,
    private val transactionManager: PlatformTransactionManager,
) {
    @Test
    fun `실행 중인 버전이 선정표와 같다`() {
        assertEquals(25, Runtime.version().feature())
        assertEquals("2.4.21", KotlinVersion.CURRENT.toString())
        assertEquals("4.2.1", SpringBootVersion.getVersion())
        assertEquals("7.1.1", SpringVersion.getVersion())
        assertEquals("7.4.18.Final", Version.getVersionString())
    }

    @Test
    fun `실제 PostgreSQL 18에 연결하고 Flyway가 적용된다`() {
        val serverVersion = jdbcClient.sql("show server_version_num").query(String::class.java).single().toInt()
        assertEquals(18, serverVersion / 10_000)
        assertTrue(flyway.info().applied().isNotEmpty())
        assertEquals(0, flyway.info().pending().size)
    }

    @Test
    fun `트랜잭션 관리자는 JpaTransactionManager 하나다`() {
        assertInstanceOf(JpaTransactionManager::class.java, transactionManager)
    }
}
