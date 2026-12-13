package com.shilapi.xcertplay.network

import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.DelayQueue
import java.util.concurrent.Delayed
import java.util.concurrent.TimeUnit

/**
 * One attempt per turn. A dead address used to occupy the only worker for at least
 * 7 * 3 s + 6 * 1.5 s, the entire time allowed for the first incoming connection.
 */
internal class CarPlayProbeQueue {
    class Target(val endpoint: CarPlayBonjourEndpoint, val address: InetAddress)
    class Attempt(val target: Target, val number: Int, delayMs: Long) : Delayed {
        private val due = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delayMs)
        override fun getDelay(unit: TimeUnit) = unit.convert(due - System.nanoTime(), TimeUnit.NANOSECONDS)
        override fun compareTo(other: Delayed) = (due - (other as Attempt).due).compareTo(0L)
    }

    private val pending = DelayQueue<Attempt>()
    private val current = mutableMapOf<Pair<String, Boolean>, Target>()
    private var closed = false

    @Synchronized fun resolved(endpoint: CarPlayBonjourEndpoint, address: InetAddress) {
        if (closed) return
        val key = endpoint.serviceName to (address is Inet4Address)
        val old = current[key]
        if (old?.address == address && old.endpoint.port == endpoint.port) return
        val target = Target(endpoint, address)
        current[key] = target
        pending.offer(Attempt(target, 1, 0))
    }

    @Synchronized fun removed(name: String, ipv4: Boolean) {
        current.remove(name to ipv4)
    }

    @Synchronized private fun current(target: Target) =
        current[target.endpoint.serviceName to (target.address is Inet4Address)] === target

    fun poll(waitMs: Long): Attempt? {
        val next = pending.poll(waitMs, TimeUnit.MILLISECONDS) ?: return null
        return next.takeIf { current(it.target) }
    }

    @Synchronized fun retry(attempt: Attempt, delayMs: Long) {
        if (current(attempt.target)) pending.offer(Attempt(attempt.target, attempt.number + 1, delayMs))
    }

    @Synchronized fun close() {
        closed = true
        current.clear()
        pending.clear()
    }
}
