#!/bin/sh
set -eu

# Helper: POSIX-portable URL-decoder for percent-encoded URI components (e.g. %40 -> @)
url_decode() {
    awk -v s="$1" 'BEGIN {
        hexchars = "0123456789abcdef"
        out = ""
        for (i = 1; i <= length(s); i++) {
            c = substr(s, i, 1)
            if (c == "%" && i + 2 <= length(s)) {
                h1 = index(hexchars, tolower(substr(s, i + 1, 1)))
                h2 = index(hexchars, tolower(substr(s, i + 2, 1)))
                if (h1 > 0 && h2 > 0) {
                    out = out sprintf("%c", (h1 - 1) * 16 + (h2 - 1))
                    i += 2
                    continue
                }
            } else if (c == "+") {
                out = out " "
                continue
            }
            out = out c
        }
        printf "%s", out
    }'
}

# Ensure the upload directory exists (warn rather than crash if read-only)
if [ -n "${UPLOAD_DIR:-}" ]; then
    mkdir -p "$UPLOAD_DIR" 2>/dev/null || echo "Warning: could not create UPLOAD_DIR=$UPLOAD_DIR" >&2
fi

# Convert DATABASE_URL (postgres:// or postgresql://) to Spring JDBC variables
# when DB_URL is not explicitly provided.
if [ -z "${DB_URL:-}" ] && [ -n "${DATABASE_URL:-}" ]; then
    case "$DATABASE_URL" in
        postgres://*|postgresql://*)
            rest="${DATABASE_URL#*://}"
            case "$rest" in
                *@*)
                    creds="${rest%@*}"
                    hostpath="${rest##*@}"
                    ;;
                *)
                    creds=""
                    hostpath="$rest"
                    ;;
            esac

            export DB_URL="jdbc:postgresql://${hostpath}"

            if [ -n "$creds" ]; then
                if [ -z "${DB_USERNAME:-}" ]; then
                    raw_user="${creds%%:*}"
                    export DB_USERNAME="$(url_decode "$raw_user")"
                fi
                if [ -z "${DB_PASSWORD:-}" ]; then
                    case "$creds" in
                        *:*)
                            raw_pass="${creds#*:}"
                            export DB_PASSWORD="$(url_decode "$raw_pass")"
                            ;;
                    esac
                fi
            fi
            ;;
        jdbc:postgresql://*)
            export DB_URL="$DATABASE_URL"
            ;;
    esac
fi

set -f
# shellcheck disable=SC2086
exec java ${JAVA_OPTS:-} -jar /app/app.jar
