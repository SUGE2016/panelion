package com.cloume.maps.flexibleKanban.service;

import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Short-lived state → PKCE verifier. Avoids depending on HttpSession
 * while the API stays JWT / STATELESS.
 */
@Component
public class AuthPkceStore {

    private static final long TTL_MS = 10 * 60 * 1000L;

    public static class Ticket {
        public final String verifier;
        public final String returnTo;
        public final boolean remember;

        Ticket(String verifier, String returnTo, boolean remember) {
            this.verifier = verifier;
            this.returnTo = returnTo == null ? "" : returnTo;
            this.remember = remember;
        }
    }

    private static class Entry {
        final String verifier;
        final String returnTo;
        final boolean remember;
        final long expiresAt;

        Entry(String verifier, String returnTo, boolean remember, long expiresAt) {
            this.verifier = verifier;
            this.returnTo = returnTo == null ? "" : returnTo;
            this.remember = remember;
            this.expiresAt = expiresAt;
        }
    }

    private final ConcurrentHashMap<String, Entry> pending = new ConcurrentHashMap<String, Entry>();

    public void put(String state, String verifier) {
        put(state, verifier, "");
    }

    public void put(String state, String verifier, String returnTo) {
        put(state, verifier, returnTo, false);
    }

    public void put(String state, String verifier, String returnTo, boolean remember) {
        evictExpired();
        pending.put(state, new Entry(verifier, returnTo, remember, System.currentTimeMillis() + TTL_MS));
    }

    public String take(String state) {
        Ticket ticket = takeTicket(state);
        return ticket == null ? null : ticket.verifier;
    }

    public Ticket takeTicket(String state) {
        Entry entry = pending.remove(state);
        if (entry == null || entry.expiresAt < System.currentTimeMillis()) {
            return null;
        }
        return new Ticket(entry.verifier, entry.returnTo, entry.remember);
    }

    private void evictExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Entry>> it = pending.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().expiresAt < now) {
                it.remove();
            }
        }
    }
}
