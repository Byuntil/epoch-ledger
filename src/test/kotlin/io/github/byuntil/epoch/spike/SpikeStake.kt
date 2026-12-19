package io.github.byuntil.epoch.spike

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.math.BigInteger

@Entity
@Table(name = "spike_stake")
class SpikeStake(
    @Id
    val id: Long,
    @Column(name = "amount_wei", precision = 38, scale = 0, nullable = false)
    val amountWei: BigInteger,
)
