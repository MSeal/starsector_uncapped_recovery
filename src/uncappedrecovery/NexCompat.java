package uncappedrecovery;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Strategy for whether and how to route a station {@code engage} through a
 * Nexerelin-aware implementation. Injected into {@link UncappedMarketCMD} so
 * the router's branching logic can be unit-tested without touching the actual
 * Nex classpath.
 *
 * <p>The contract is intentionally a single method that returns a tri-state
 * via {@code Boolean}: a non-null value means "I handled it, here's the
 * result, do not call vanilla"; {@code null} means "fall back to the vanilla
 * path." That keeps the router's branch a single null-check.
 *
 * <p>The default implementation is {@link DefaultNexCompat}.
 */
interface NexCompat {

    /**
     * @return the result of the Nex-delegated {@code execute(...)} call, or
     *         {@code null} if this strategy is not handling the call (Nex not
     *         installed, optional Nex classes failed to load, or the delegate
     *         itself threw — all surfaced uniformly as "not handled, please
     *         fall back").
     */
    Boolean tryDelegate(String ruleId, InteractionDialogAPI dialog,
                        List<Misc.Token> params, Map<String, MemoryAPI> memoryMap);
}
