package hu.szozsak.account;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts attempts per key and refuses once a key has used up its allowance. A key's count starts over a
 * window after its first counted attempt. In memory only: a restart forgives everyone.
 */
public final class AttemptLimiter {

	private final int allowance;
	private final Cache<String, AtomicInteger> counts;

	public AttemptLimiter(int allowance, Duration window) {
		this.allowance = allowance;
		this.counts = Caffeine.newBuilder().expireAfterWrite(window).maximumSize(100_000).build();
	}

	public boolean exhausted(String key) {
		AtomicInteger count = counts.getIfPresent(key);
		return count != null && count.get() >= allowance;
	}

	public void count(String key) {
		counts.get(key, k -> new AtomicInteger()).incrementAndGet();
	}

	public void forgive(String key) {
		counts.invalidate(key);
	}
}
