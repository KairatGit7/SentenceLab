# Source from the repository root: . ./tools/env.sh
# Keep the project's JDK and Android tools local to this terminal session.

_sentencelab_find_jdk() {
    # This function runs in a subshell, so zsh options do not leak to the caller.
    if [ -n "${ZSH_VERSION:-}" ]; then
        setopt nonomatch
    fi
    for _sentencelab_candidate in \
        "${JAVA_HOME:-}" \
        "$HOME/.local/share/sentencelab/jdk-21" \
        /usr/lib/jvm/java-21-openjdk \
        "$HOME"/.jabba/jdk/* \
        "$HOME"/.sdkman/candidates/java/* \
        /usr/lib/jvm/* \
        /opt/android-studio/jbr \
        /Library/Java/JavaVirtualMachines/*/Contents/Home
    do
        [ -x "$_sentencelab_candidate/bin/java" ] || continue
        [ -x "$_sentencelab_candidate/bin/javac" ] || continue
        [ -x "$_sentencelab_candidate/bin/jlink" ] || continue
        # GraalVM's extra java.base dependencies break Android's JDK image transform.
        if [ -f "$_sentencelab_candidate/release" ] && \
            grep -q '^GRAALVM_VERSION=' "$_sentencelab_candidate/release"; then
            continue
        fi
        case "$("$_sentencelab_candidate/bin/javac" -version 2>&1)" in
            "javac 21"*) printf '%s\n' "$_sentencelab_candidate"; return 0 ;;
        esac
    done
    return 1
}

_sentencelab_jdk=$(_sentencelab_find_jdk) || _sentencelab_jdk=
unset -f _sentencelab_find_jdk

if [ -z "$_sentencelab_jdk" ]; then
    printf '%s\n' 'SentenceLab needs a standard full JDK 21 (including javac and jlink, not GraalVM). Install one and set JAVA_HOME.' >&2
    unset _sentencelab_jdk _sentencelab_candidate
    return 1
fi

_sentencelab_sdk=
for _sentencelab_candidate in \
    "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" \
    "$HOME/Android/Sdk" "$HOME/Library/Android/sdk" /opt/android-sdk
do
    [ -d "$_sentencelab_candidate/platform-tools" ] || continue
    _sentencelab_sdk=$_sentencelab_candidate
    break
done

if [ -z "$_sentencelab_sdk" ]; then
    printf '%s\n' 'Android SDK not found. Install it and set ANDROID_HOME before sourcing tools/env.sh.' >&2
    unset _sentencelab_jdk _sentencelab_sdk _sentencelab_candidate
    return 1
fi

export JAVA_HOME="$_sentencelab_jdk"
export ANDROID_HOME="$_sentencelab_sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
for _sentencelab_candidate in \
    "$ANDROID_HOME/emulator" "$ANDROID_HOME/platform-tools" \
    "$ANDROID_HOME/cmdline-tools/latest/bin" "$JAVA_HOME/bin"
do
    case ":$PATH:" in
        *":$_sentencelab_candidate:"*) ;;
        *) PATH="$_sentencelab_candidate:$PATH" ;;
    esac
done
# An existing JDK entry may be behind /usr/bin; JAVA_HOME and java must agree.
case "$PATH" in
    "$JAVA_HOME/bin"|"$JAVA_HOME/bin":*) ;;
    *) PATH="$JAVA_HOME/bin:$PATH" ;;
esac
export PATH
unset _sentencelab_jdk _sentencelab_sdk _sentencelab_candidate
