package io.github.byuntil.epoch.common

// DB의 IDENTITY는 1부터 발급하므로 MemberId와 PoolId는 0도 거절한다.

@JvmInline
value class MemberId(val value: Long) {
    init {
        require(value > 0) { "MemberId는 0보다 커야한다: $value" }
    }
}

@JvmInline
value class PoolId(val value: Long) {
    init {
        require(value > 0) { "PoolId는 0보다 커야한다: $value" }
    }
}

@JvmInline
value class Epoch(val value: Long) {
    init {
        // 0은 제네시스 에포크다.
        require(value >= 0) { "Epoch는 0보다 크거나 같아야 한다: $value" }
    }
}
