package io.github.byuntil.epoch.ledger

/** 거절 사유의 큰 분류. 제품 코드의 하위 타입은 이보다 잘게 나눠도 된다. */
enum class Rejection {
    INSUFFICIENT_BALANCE,

    /** 없는 계정, 같은 계정, 네트워크나 자산이 맞지 않는 계정. */
    INVALID_ACCOUNTS,

    /** 분개표에 없는 조합, 소유자 불일치, 일반 진입점에 들어온 반대 분개 종류. */
    RULE_VIOLATION,
    KEY_CONFLICT,

    /** 없는 원전표, 네트워크가 다른 원전표, 이미 반전된 원전표, 반대 분개 자체의 반전. */
    INVALID_REVERSAL,

    /** 결과 잔액이 10^38 wei 이상. 거절 대신 예외로 처리한다면 쓰지 않는다. */
    BALANCE_LIMIT,
}

sealed interface Outcome {
    /** 새로 기록했거나, 같은 요청의 기존 전표를 돌려받았다. */
    data class Accepted(val journalId: JournalId, val groupId: Long) : Outcome

    data class Rejected(val reason: Rejection) : Outcome
}

/**
 * 통합 테스트가 [PostingResult]의 하위 타입을 아는 유일한 곳이다.
 * else 없이 when으로 모든 하위 타입을 옮긴다. 하위 타입을 추가하면 여기서 컴파일이 실패해야 한다.
 */
fun PostingResult.toOutcome(): Outcome = TODO("M1-3 과제 1: 하위 타입을 정한 뒤 연결한다")
