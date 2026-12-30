# Sourced by format.sh and detekt.sh: runs a jar of a pinned version. The jar is downloaded once and kept in the
# cache; its SHA-256 is checked on every run.

# kotlin_tool <file name> <url> <sha256>: prints the path of the jar.
kotlin_tool() {
    local dir="${XDG_CACHE_HOME:-$HOME/.cache}/bitmessages-tools"
    local jar="$dir/$1"
    if [ ! -f "$jar" ]; then
        mkdir -p "$dir"
        echo "Downloading $1" >&2
        local part
        part="$(mktemp "$dir/$1.XXXXXX")"
        if ! curl -fsSL --retry 3 -o "$part" "$2"; then
            rm -f "$part"
            echo "Could not download $2" >&2
            return 1
        fi
        mv "$part" "$jar"
    fi
    local sum
    if command -v sha256sum >/dev/null; then sum="$(sha256sum "$jar")"; else sum="$(shasum -a 256 "$jar")"; fi
    if [ "${sum%% *}" != "$3" ]; then
        rm -f "$jar"
        echo "$1 has a wrong SHA-256 (${sum%% *}). It is deleted, run again." >&2
        return 1
    fi
    echo "$jar"
}

# The java of JAVA_HOME, or else the one on the PATH.
kotlin_tool_java() {
    if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
        "$JAVA_HOME/bin/java" "$@"
    elif command -v java >/dev/null; then
        java "$@"
    else
        echo "No java found. Install JDK 21 or set JAVA_HOME." >&2
        return 1
    fi
}
