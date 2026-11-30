package id.ac.unsil.freshstock.controller;

import id.ac.unsil.freshstock.exception.ValidationException;
import id.ac.unsil.freshstock.model.Admin;
import java.util.Optional;

/** Sesi bersama antar-controller; hanya menyimpan identitas, tidak menyimpan password/hash. */
public final class AdminSession {

    private long version;
    private State state;

    public record SessionAdmin(long id, String username) { }
    record State(long version, SessionAdmin admin) { }

    public synchronized Optional<SessionAdmin> currentAdmin() {
        return state == null ? Optional.empty() : Optional.of(state.admin());
    }

    synchronized Optional<State> state() { return Optional.ofNullable(state); }

    synchronized long beginLogin() {
        state = null;
        return ++version;
    }

    synchronized boolean completeLogin(long attempt, Admin admin) {
        if (admin == null || admin.getId() <= 0) { throw new ValidationException("Identitas administrator tidak valid."); }
        if (attempt != version) { return false; }
        state = new State(version, new SessionAdmin(admin.getId(), admin.getUsername()));
        return true;
    }

    synchronized boolean isAttemptCurrent(long attempt) { return attempt == version; }
    synchronized boolean isCurrent(State expected) { return state != null && state.version() == expected.version(); }

    public synchronized void logout() {
        version++;
        state = null;
    }
}
