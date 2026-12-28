package io.github.byuntil.epoch.ledger

/** 일반 전표 18종의 분개 규칙. DB와 Spring을 쓰지 않는 순수 함수다. */
object PostingRules {
    /** [kind]에 허용된 (차변, 대변) 계정 종류 조합인가. */
    fun allowsAccounts(kind: JournalKind, debit: AccountKind, credit: AccountKind): Boolean =
        TODO("M1-3 과제 2")

    /** 허용된 조합의 두 계정이 [kind]가 요구하는 같은 고객 또는 같은 풀 소유인가. */
    fun allowsOwners(kind: JournalKind, debit: Account, credit: Account): Boolean =
        TODO("M1-3 과제 2")
}
