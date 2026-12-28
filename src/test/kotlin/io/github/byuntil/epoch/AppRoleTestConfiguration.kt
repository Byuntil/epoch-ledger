package io.github.byuntil.epoch

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.postgresql.PostgreSQLContainer
import java.sql.Connection

/** 앱은 실행 계정으로, Flyway는 컨테이너의 관리자 계정으로 연결한다. */
@TestConfiguration(proxyBeanMethods = false)
@Import(PostgresTestConfiguration::class)
class AppRoleTestConfiguration {
    // JdbcConnectionDetails 빈이 있으면 @ServiceConnection은 Flyway용 연결만 등록한다.
    @Bean
    fun appRoleConnectionDetails(postgres: PostgreSQLContainer): JdbcConnectionDetails =
        object : JdbcConnectionDetails {
            override fun getUsername() = PostgresTestConfiguration.APP_USER
            override fun getPassword() = PostgresTestConfiguration.APP_PASSWORD
            override fun getJdbcUrl(): String = postgres.jdbcUrl
        }

    @Bean
    fun adminDatabase(postgres: PostgreSQLContainer) =
        AdminDatabase(DriverManagerDataSource(postgres.jdbcUrl, postgres.username, postgres.password))
}

/** 픽스처 준비와 커밋 결과 확인에 쓰는 별도 연결. DataSource 빈으로 등록하면 앱의 자동 구성이 바뀐다. */
class AdminDatabase(private val dataSource: DriverManagerDataSource) {
    val jdbc: JdbcClient = JdbcClient.create(dataSource)

    fun <T> inTransaction(action: (Connection) -> T): T =
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                action(connection).also { connection.commit() }
            } catch (e: Throwable) {
                connection.rollback()
                throw e
            }
        }
}
