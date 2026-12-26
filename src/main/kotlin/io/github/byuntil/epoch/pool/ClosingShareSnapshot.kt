package io.github.byuntil.epoch.pool

import io.github.byuntil.epoch.common.MemberId
import io.github.byuntil.epoch.common.Money
import java.util.List.copyOf

data class ShareEntry(val memberId: MemberId, val principal: Money)

/** 마감 시점의 회원별 원금. 만든 뒤에는 순서, 개수, 합계가 바뀌지 않는다. */
class ClosingShareSnapshot(entries: List<ShareEntry>) {
    // toList()의 결과는 MutableList로 캐스팅해 바꿀 수 있으므로 불변 목록으로 복사한다.
    val entries: List<ShareEntry> = copyOf(entries)

    init {
        require(this.entries.isNotEmpty()) { "빈 목록은 허용하지 않는다" }
        require(this.entries.map { it.memberId }.toSet().size == this.entries.size) {
            "중복된 member는 허용하지 않는다"
        }
    }

    // 생성할 때 계산해 자산이 섞이거나 상한을 넘는 목록을 바로 거절한다.
    val total: Money = this.entries.map { it.principal }.reduce { sum, next -> sum + next }
}
