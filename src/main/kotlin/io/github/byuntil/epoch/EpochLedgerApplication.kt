package io.github.byuntil.epoch

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class EpochLedgerApplication

fun main(args: Array<String>) {
    runApplication<EpochLedgerApplication>(*args)
}
