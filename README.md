# epoch-ledger

> 10만 명의 참여자와 1,000개의 모의 Ethereum 검증인을 대상으로, 동시 신청·정산 중단·외부 응답 유실 상황에서도 중복과 누락 없이 정산을 복구하고, 고객별·풀별·전체 자산의 정합성을 1 wei 단위까지 검증하는 스테이킹 금융 백엔드 시스템.

Ethereum의 외부 상태와 고객 자산 원장을 분리한 모의 금융 백엔드입니다.

**기술 검증 단계** · 업무 기능 구현 및 성능 실측 전 · 실제 자금과 온체인 쓰기를 사용하지 않습니다.

## 설계 목표 · Not yet measured

모든 규모는 합성 데이터 기준이며 아직 측정한 값이 없습니다. 검증이 끝나면 측정 환경과 결과를 별도의 Verified Results로 공개합니다.

```text
Design Targets
  100,000   Staking Participants
    1,000   Simulated Validators
   32,000   ETH Under Management (Simulated)
    1,000   Peak Read RPS

Financial Integrity Targets
        0   Duplicate Settlements
        0   Missing Settlements
        0   Over-allocations
        0   Unexplained Differences (Wei)
        0   Unknowns Reported as Success
```

외부 증거가 없는 거래는 억지로 종결하지 않습니다. 미해결 건수는 차이 금액과 별도로 공개합니다.

## 기술과 진행 순서

Java/Spring 경험을 바탕으로 Kotlin을 학습합니다. **P0 핵심 MVP(1만 명)**와 **P1-1 공식 목표(10만 명)**는 플랫폼 스레드 기반 Spring MVC로 먼저 완성하고, **P1-2 후속 선택 확장**에서 P vs V + R04 경량 비교(여유 시 A/K 4모델 확장), E15, 백업/복원, Hoodi 읽기 연동 등을 순차 진행합니다.

## 빌드와 테스트

JDK 25와 실행 중인 Docker가 필요합니다. 테스트는 Testcontainers로 PostgreSQL 18을 띄웁니다.

```bash
export JAVA_HOME=/path/to/jdk-25
./gradlew clean build
```

## 문서

- [기술 결정 기록(ADR)](docs/adr/README.md)
- [Kotlin/JVM 버전과 호환성](docs/adr/01-jvm-stack.md)
