package com.justwent.androidnga.bu.user;

import java.util.List;
import java.util.Objects;

/** One transient delete intent. Resolve against the current account/session, never a saved index. */
public final class AccountRemovalSession {
    private final String userId;
    private final String sessionId;
    private final String nickname;
    private boolean open = true;

    public AccountRemovalSession(String userId, String sessionId, String nickname) {
        this.userId = userId;
        this.sessionId = sessionId;
        this.nickname = nickname;
    }

    public String getUserId() { return userId; }
    public String getNickname() { return nickname; }
    public boolean isOpen() { return open; }

    /** Consumed before returning an index, so a repeated/late callback cannot delete twice. */
    public int confirm(List<String> currentUserIds, List<String> currentSessionIds) {
        if (!open) return -1;
        open = false;
        if (currentUserIds.size() != currentSessionIds.size()) return -1;
        for (int index = 0; index < currentUserIds.size(); index++) {
            if (Objects.equals(userId, currentUserIds.get(index))
                    && Objects.equals(sessionId, currentSessionIds.get(index))) return index;
        }
        return -1;
    }

    public boolean cancel() {
        if (!open) return false;
        open = false;
        return true;
    }
}
