package io.github.byuntil.epoch.spike

import org.springframework.stereotype.Service

/**
 * S02에서 직접 작성할 클래스. 생성자 의존성과 트랜잭션 선언도 직접 정한다.
 *
 * 한 트랜잭션에서 다음 순서를 지킨다.
 * 1. JPA로 [SpikeStake]를 저장한다.                     → 실패 지점 AFTER_JPA_FLUSH
 * 2. JDBC로 spike_journal에 같은 금액을 넣는다.         → 실패 지점 AFTER_JDBC_JOURNAL
 * 3. JDBC로 spike_job을 넣는다.                         → 실패 지점 BEFORE_COMPLETION
 * 4. [TransactionProbe.trace] 결과를 반환한다.
 *
 * 실패 지점에서는 [TransactionProbe.rowCounts]를 담아 [FailureKind]에 맞는 예외를 던진다.
 * SAVEPOINT는 쓰지 않는다.
 */
@Service
class SharedTransactionSpikeService {
    fun place(command: SpikeCommand): TransactionTrace = TODO("S02: 직접 작성")
}
