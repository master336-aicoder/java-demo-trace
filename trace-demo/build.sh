#!/usr/bin/env bash
# One-shot build + run for the mini tracing SDK demos.
# Verified on: Windows Git Bash (JDK 21.0.2) and Kylin V10 SP3 (OpenJDK 21.0.2).
#
#   bash build.sh
#
# No Maven required: the SDK itself is zero-dependency. Only the javaagent
# needs Byte Buddy, which is downloaded once from Maven Central.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

# JDK discovery: server uses /opt/jdk/jdk-21.0.2, Windows uses PATH.
if [ -z "${JAVA_HOME:-}" ] && [ -x /opt/jdk/jdk-21.0.2/bin/javac ]; then
    JAVA_HOME=/opt/jdk/jdk-21.0.2
fi
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
    JAVAC="$JAVA_HOME/bin/javac"
    JAVA="$JAVA_HOME/bin/java"
    JAR="$JAVA_HOME/bin/jar"
else
    JAVAC=javac
    JAVA=java
    JAR=jar
fi

# Windows javac/java are native binaries: ';' classpath separator + relative paths.
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) CP_SEP=';' ;;
    *)                    CP_SEP=':' ;;
esac

export LC_ALL=C.UTF-8
BB_VER=1.18.11
BB_JAR="lib/byte-buddy-$BB_VER.jar"

echo "=== [0] Toolchain ==="
"$JAVA" -version 2>&1 | head -2
"$JAVAC" -version 2>&1
echo "  classpath separator = '$CP_SEP'"

rm -rf build
mkdir -p build/classes build/agent build/formats lib

echo "=== [1] Byte Buddy dependency (agent only) ==="
if [ ! -f "$BB_JAR" ]; then
    curl -fsSL -o "$BB_JAR" \
        "https://repo.maven.apache.org/maven2/net/bytebuddy/byte-buddy/$BB_VER/byte-buddy-$BB_VER.jar"
fi
ls -lh "$BB_JAR"

echo "=== [2] javac: SDK core / propagation / async / export / demo (zero dependency) ==="
find src/main/java -name "*.java" -not -path "*/agent/*" | sort > build/sources.txt
"$JAVAC" -encoding UTF-8 -d build/classes @build/sources.txt
echo "  compiled $(wc -l < build/sources.txt) source files"

echo "=== [3] javac: javaagent (needs Byte Buddy) ==="
"$JAVAC" -encoding UTF-8 -cp "build/classes${CP_SEP}${BB_JAR}" -d build/classes \
    src/main/java/com/example/trace/agent/MethodAdvice.java \
    src/main/java/com/example/trace/agent/TraceAgent.java

echo "=== [4] Package a self-contained javaagent jar ==="
( cd build/agent && "$JAR" xf "../../$BB_JAR" )
rm -f build/agent/META-INF/MANIFEST.MF \
      build/agent/META-INF/*.SF build/agent/META-INF/*.RSA build/agent/META-INF/*.DSA
cp -r build/classes/com build/agent/
cat > build/MANIFEST.MF <<'EOF'
Manifest-Version: 1.0
Premain-Class: com.example.trace.agent.TraceAgent
Can-Retransform-Classes: true
Can-Redefine-Classes: true

EOF
( cd build/agent && "$JAR" cfm ../trace-agent.jar ../MANIFEST.MF . )
ls -lh build/trace-agent.jar

echo "=== [5] TestRunner (self-contained assertions) ==="
"$JAVA" -cp build/classes com.example.trace.demo.TestRunner

echo "=== [6] ManualDemo (nested spans + async hand-off) ==="
"$JAVA" -cp build/classes com.example.trace.demo.ManualDemo

echo "=== [7] PropagationDemo (W3C / B3 / sw8 + real cross-process TCP) ==="
"$JAVA" -cp build/classes com.example.trace.demo.PropagationDemo

echo "=== [8] ProductCompareDemo (OTLP / Zipkin v2 / SkyWalking segment) ==="
"$JAVA" -cp build/classes com.example.trace.demo.ProductCompareDemo

echo "=== [9] AgentDemo (javaagent, zero tracing code in BusinessService) ==="
"$JAVA" -javaagent:build/trace-agent.jar -cp build/classes com.example.trace.demo.AgentDemo

echo "=== [10] Artifacts ==="
find build -maxdepth 2 -type f | sort
echo "========== ALL CHECKS PASSED =========="
