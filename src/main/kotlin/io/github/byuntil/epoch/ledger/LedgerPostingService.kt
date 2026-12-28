package io.github.byuntil.epoch.ledger

import org.springframework.stereotype.Service

/** 잔액을 바꾸는 유일한 경로. */
// TODO(M1-3 과제 4): 트랜잭션 경계를 정한다.
@Service
class LedgerPostingService(private val repository: LedgerRepository) {
    fun post(command: PostCommand): PostingResult = TODO("M1-3 과제 4")

    fun reverse(command: ReverseCommand): PostingResult = TODO("M1-3 과제 5")
}
