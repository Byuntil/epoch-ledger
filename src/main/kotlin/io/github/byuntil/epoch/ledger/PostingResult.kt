package io.github.byuntil.epoch.ledger

/** 전기와 반대 분개의 결과. 정상 업무 거절은 예외가 아니라 이 계층의 값으로 돌려준다. */
sealed interface PostingResult {
    data class Posted(
        val journalId: JournalId,
        val groupId: JournalGroupId
    ) : PostingResult

    data class AlreadyPosted(
        val journalId: JournalId,
        val groupId: JournalGroupId
    ) : PostingResult

    data object InsufficientBalance : PostingResult
    data object InvalidAccounts : PostingResult
    data object RuleViolation : PostingResult
    data object KeyConflict : PostingResult
    data object InvalidReversal : PostingResult
}
