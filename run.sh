#!/usr/bin/env sh
# ---------------------------------------------------------------
#  RBAC 持久化层演示的一键运行脚本（Linux / macOS）
#
#  ./run.sh          使用 db.properties 里的 db.current
#  ./run.sh sqlite   强制跑 SQLite，不需要安装任何数据库
#  ./run.sh mysql    强制跑 MySQL
#  ./run.sh all      跑配置里的所有族并比对结果
#
#  需要 JDK 17 及以上。有 Maven 就用 Maven 构建，
#  没有 Maven 时复用已经存在的 target/classes。
# ---------------------------------------------------------------

cd "$(dirname "$0")" || exit 1

if ! command -v java >/dev/null 2>&1; then
    echo "[错误] 找不到 java，请安装 JDK 17 及以上并加入 PATH，可用 java -version 检查"
    exit 1
fi

FAMILY="$1"

# classpath 分隔符跟着系统走：Windows 的 Git Bash 里 java 仍然按 ; 解析
case "$(uname -s 2>/dev/null)" in
    MINGW*|MSYS*|CYGWIN*) SEP=';' ;;
    *)                    SEP=':' ;;
esac
CP="target/classes${SEP}target/lib/*"

if command -v mvn >/dev/null 2>&1; then
    echo "[1/2] 使用 Maven 构建 ..."
    if ! mvn -B -q clean package; then
        echo "[错误] 构建失败，请查看上面的输出"
        exit 1
    fi
elif [ -f "target/classes/com/rbac/demo/DemoMain.class" ]; then
    echo "[跳过] 未找到 Maven，复用已有的 target/classes"
else
    echo "[错误] 既没有 Maven 也没有已构建的产物"
    echo "       请安装 Maven，或者用 IntelliJ IDEA 打开 pom.xml 直接运行 com.rbac.demo.DemoMain"
    exit 1
fi

if [ -z "$FAMILY" ] || [ "$FAMILY" = "all" ]; then
    echo "[2/2] 按 db.properties 里的 db.current 运行 ..."
    java -cp "$CP" com.rbac.demo.DemoMain
    CODE=$?
else
    echo "[2/2] 在族 $FAMILY 上运行 ..."
    java -cp "$CP" com.rbac.demo.DemoMain "$FAMILY"
    CODE=$?
fi

echo
if [ "$CODE" -eq 0 ]; then
    echo "[完成] 退出码 0"
else
    echo "[失败] 退出码 $CODE，请查看上面的输出"
    echo "       如果某个数据库连不上，可以试：./run.sh sqlite"
fi
exit "$CODE"
