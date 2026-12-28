package io.github.byuntil.epoch.ledger

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

data class OpenedAccount(val account: Account, val balance: Balance)

@Service
class AccountOpeningService(private val repository: LedgerRepository) {
    /** 계정과 0원 잔액을 함께 만든다. 이미 있으면 기존 계정과 현재 잔액을 그대로 돌려준다. */
    // Spring은 기본적으로 검사 예외에서 커밋한다.
    @Transactional(rollbackFor = [Exception::class])
    fun open(command: OpenAccountCommand): OpenedAccount {
        val created = repository.insertAccountIfAbsent(command)
        if (created != null) repository.insertZeroBalance(created.id)

        val account = created
            ?: checkNotNull(repository.findAccount(command.network, command.asset, command.kind, command.ownerKey)) {
                "충돌한 계정을 찾을 수 없다: ${command.kind} ${command.ownerKey}"
            }
        // 기존 계정에 잔액 행이 없으면 손상된 상태다. 0원으로 채우면 손상을 숨긴다.
        val balance = checkNotNull(repository.findBalance(account.id)) { "잔액 행이 없다: ${account.id}" }
        return OpenedAccount(account, balance)
    }
}
