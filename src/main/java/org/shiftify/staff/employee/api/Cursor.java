package org.shiftify.staff.employee.api;

import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.UUID;

/** An opaque page cursor: the base64url-encoded id of the last employee on the previous page. */
final class Cursor {
    private Cursor() {
    }

    static String of(UUID id) {
        var bytes = ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }

    static @Nullable UUID parse(@Nullable String cursor) {
        if (cursor == null) {
            return null;
        }
        try {
            var bytes = ByteBuffer.wrap(Base64.getUrlDecoder().decode(cursor));
            if (bytes.remaining() != 16) {
                throw invalid();
            }
            return new UUID(bytes.getLong(), bytes.getLong());
        } catch (IllegalArgumentException malformed) {
            throw invalid();
        }
    }

    private static ApiProblem invalid() {
        return ApiProblem.badRequest("cursor", "INVALID_CURSOR", "The cursor is not one this API returned.");
    }
}
