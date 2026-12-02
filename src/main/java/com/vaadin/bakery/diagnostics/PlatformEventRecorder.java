package com.vaadin.bakery.diagnostics;

import com.vaadin.flow.router.NavigationEndedEvent;
import com.vaadin.flow.server.RequestEndedEvent;
import com.vaadin.flow.server.RequestStartedEvent;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.SessionLockAcquiredEvent;
import com.vaadin.flow.server.SessionLockReleasedEvent;
import com.vaadin.flow.server.SessionLockRequestedEvent;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.communication.RpcInvocationEndedEvent;
import com.vaadin.flow.server.communication.RpcInvocationStartedEvent;
import com.vaadin.flow.server.data.DataCountEndedEvent;
import com.vaadin.flow.server.data.DataCountStartedEvent;
import com.vaadin.flow.server.data.DataFetchEndedEvent;
import com.vaadin.flow.server.data.DataFetchStartedEvent;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Listens to the platform on the 25.3 service event bus and keeps the numbers a
 * generic monitoring tool cannot produce: how long session locks are held, how
 * chatty a view is, and how many data provider queries a page costs.
 *
 * This is deliberately small. It is not a monitoring product, it is the
 * instrument that makes two claims in the specifications checkable.
 */
@Component
public class PlatformEventRecorder implements VaadinServiceInitListener {

    private final AtomicLong lockRequests = new AtomicLong();
    private final AtomicLong lockAcquisitions = new AtomicLong();
    private final AtomicLong lockReleases = new AtomicLong();
    private final AtomicLong longestLockMillis = new AtomicLong();
    private final AtomicLong rpcInvocations = new AtomicLong();
    private final AtomicLong dataCountQueries = new AtomicLong();
    private final AtomicLong dataFetchQueries = new AtomicLong();
    private final AtomicLong undeliveredInvocations = new AtomicLong();
    private final Map<String, Long> fetchesByCaller = new ConcurrentHashMap<>();
    private final AtomicLong longestRpcMillis = new AtomicLong();
    private final AtomicLong requests = new AtomicLong();
    private final AtomicLong failedRequests = new AtomicLong();
    private final AtomicLong requestMillis = new AtomicLong();
    private final AtomicLong longestRequestMillis = new AtomicLong();
    /** Navigations by the first segment of the route, then by how they ended. */
    private final Map<String, Map<String, Long>> navigations = new ConcurrentHashMap<>();

    @Override
    public void serviceInit(ServiceInitEvent event) {
        var bus = event.getSource().getEventBus();

        bus.addListener(SessionLockRequestedEvent.class, requested -> lockRequests.incrementAndGet());
        bus.addListener(SessionLockAcquiredEvent.class, acquired -> lockAcquisitions.incrementAndGet());
        // The hold time comes with the event from 25.4. It used to be measured
        // here, from a thread local set when the lock was acquired, which is a
        // pairing of two events the platform now does for us.
        bus.addListener(SessionLockReleasedEvent.class, released -> {
            lockReleases.incrementAndGet();
            longestLockMillis.accumulateAndGet(released.getHoldTime().toMillis(), Math::max);
        });

        bus.addListener(RpcInvocationStartedEvent.class, rpc -> rpcInvocations.incrementAndGet());
        bus.addListener(RpcInvocationEndedEvent.class,
                rpc -> longestRpcMillis.accumulateAndGet(rpc.getDuration().toMillis(), Math::max));

        // From 25.4: every request the service handles, and every navigation
        // the router handles, with how it ended. A navigation postponed by the
        // unsaved changes guard is a navigation somebody tried and did not get,
        // which no pair of router listeners could tell from one that happened.
        bus.addListener(RequestStartedEvent.class, request -> requests.incrementAndGet());
        bus.addListener(RequestEndedEvent.class, request -> {
            long millis = request.getDuration().toMillis();
            requestMillis.addAndGet(millis);
            longestRequestMillis.accumulateAndGet(millis, Math::max);
            if (request.getFailure().isPresent()) {
                failedRequests.incrementAndGet();
            }
        });
        bus.addListener(NavigationEndedEvent.class, navigation -> navigations
                .computeIfAbsent(head(navigation.getLocation().getPath()), route -> new ConcurrentHashMap<>())
                .merge(navigation.getOutcome().getClass().getSimpleName(), 1L, Long::sum));

        // The two that matter for the Grid claim: a hidden column should not
        // produce either of these.
        bus.addListener(DataCountStartedEvent.class, count -> dataCountQueries.incrementAndGet());
        bus.addListener(DataCountEndedEvent.class, count -> {
        });
        bus.addListener(DataFetchStartedEvent.class, fetch -> {
            dataFetchQueries.incrementAndGet();
            fetchesByCaller.merge(callerName(fetch), 1L, Long::sum);
        });
        bus.addListener(DataFetchEndedEvent.class, fetch -> {
        });
    }

    /**
     * Which component asked for the data, for the per view breakdown.
     *
     * The event carries it, which is the whole reason the 25.3 fetch events
     * take a component: a query can be attributed to the grid or the combo box
     * that issued it rather than only to the request it arrived in. This used
     * to walk the stack for the first `com.vaadin.bakery` frame, which is a
     * frame of this class, because a listener runs inside the listener: the
     * column read "PlatformEventRecorder" for every fetch in the application
     * and had never read anything else.
     *
     * A filtered fetch is named as one, because a combo box loading matches for
     * what somebody typed and a grid loading its next page are the same event
     * and not the same cost.
     */
    private String callerName(DataFetchStartedEvent fetch) {
        var component = fetch.getComponent()
                .map(item -> item.getClass().getSimpleName())
                .orElse("unattributed");
        return fetch.isFiltered() ? component + " (filtered)" : component;
    }

    public void countUndeliveredInvocation() {
        undeliveredInvocations.incrementAndGet();
    }

    public long lockRequests() {
        return lockRequests.get();
    }

    public long lockAcquisitions() {
        return lockAcquisitions.get();
    }

    public long lockReleases() {
        return lockReleases.get();
    }

    public long longestLockMillis() {
        return longestLockMillis.get();
    }

    public long rpcInvocations() {
        return rpcInvocations.get();
    }

    public long dataCountQueries() {
        return dataCountQueries.get();
    }

    public long dataFetchQueries() {
        return dataFetchQueries.get();
    }

    public long undeliveredInvocations() {
        return undeliveredInvocations.get();
    }

    /** The route, without its parameters, which would make every order its own row. */
    private static String head(String path) {
        if (path == null || path.isEmpty()) {
            return "/";
        }
        int slash = path.indexOf('/');
        return slash < 0 ? path : path.substring(0, slash);
    }

    public long longestRpcMillis() {
        return longestRpcMillis.get();
    }

    public long requests() {
        return requests.get();
    }

    public long failedRequests() {
        return failedRequests.get();
    }

    public long averageRequestMillis() {
        long count = requests.get();
        return count == 0 ? 0 : requestMillis.get() / count;
    }

    public long longestRequestMillis() {
        return longestRequestMillis.get();
    }

    /** Route, then outcome, then how many: Completed, Postponed, Failed or NotShown. */
    public Map<String, Map<String, Long>> navigations() {
        var copy = new java.util.TreeMap<String, Map<String, Long>>();
        navigations.forEach((route, outcomes) -> copy.put(route, Map.copyOf(outcomes)));
        return copy;
    }

    public Map<String, Long> fetchesByCaller() {
        return Map.copyOf(fetchesByCaller);
    }

    public void reset() {
        lockRequests.set(0);
        lockAcquisitions.set(0);
        lockReleases.set(0);
        longestLockMillis.set(0);
        rpcInvocations.set(0);
        dataCountQueries.set(0);
        dataFetchQueries.set(0);
        undeliveredInvocations.set(0);
        fetchesByCaller.clear();
        longestRpcMillis.set(0);
        requests.set(0);
        failedRequests.set(0);
        requestMillis.set(0);
        longestRequestMillis.set(0);
        navigations.clear();
    }
}
