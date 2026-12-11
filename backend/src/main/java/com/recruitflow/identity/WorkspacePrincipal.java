package com.recruitflow.identity;

import java.io.Serializable;
import java.util.UUID;

public record WorkspacePrincipal(UUID userId, UUID workspaceId, String displayName, String role, String workspaceMode)
        implements Serializable {
    private static final long serialVersionUID = 1L;
}
