package io.github.byuntil.epoch

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.testcontainers.postgresql.PostgreSQLContainer
import org.testcontainers.utility.MountableFile

/** 관리자 계정으로 연결한다. 실행 계정으로 검증할 때는 AppRoleTestConfiguration을 쓴다. */
@TestConfiguration(proxyBeanMethods = false)
class PostgresTestConfiguration {
    @Bean
    @ServiceConnection
    fun postgres(): PostgreSQLContainer =
        PostgreSQLContainer("postgres:18.7-alpine")
            .withEnv("EPOCH_APP_PASSWORD", APP_PASSWORD)
            .withCopyFileToContainer(
                MountableFile.forHostPath("infra/postgres/01-app-role.sh"),
                "/docker-entrypoint-initdb.d/01-app-role.sh",
            )

    companion object {
        const val APP_USER = "epoch_app"
        const val APP_PASSWORD = "test-app-password"
    }
}
