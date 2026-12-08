#!/usr/bin/env sh
# ---------------------------------------------------------------
#  RBAC 项目一键运行脚本（Linux / macOS）
#
#  ./run.sh                    实验一演示，按 db.properties 的 db.current
#  ./run.sh sqlite             实验一演示，强制 SQLite
#  ./run.sh all                实验一演示，跑全部族并比对
#  ./run.sh service            实验三业务层演示，按当前族
#  ./run.sh service sqlite     实验三业务层演示，强制 SQLite
#  ./run.sh composite          实验二组合模式客户端对比，不需要数据库
#  ./run.sh monitor            实验四业务事件通知演示
#  ./run.sh security           实验五 API 安全控制与代理模式演示
#  ./run.sh api                实验六 REST 服务，默认 8080 端口
#
#  只有 demo、service、composite、monitor、security、api 会被当成程序名，其他参数一律当族名，
#  所以旧写法 ./run.sh sqlite 仍然有效。
#
#  需要 JDK 17 及以上。有 Maven 就用 Maven 构建，
#  没有 Maven 时复用已经存在的 target/classes。
# ---------------------------------------------------------------

cd "$(dirname "$0")" || exit 1

if ! command -v java >/dev/null 2>&1; then
    echo "[错误] 找不到 java，请安装 JDK 17 及以上并加入 PATH，可用 java -version 检查"
    exit 1
fi

PROG="$1"
FAMILY="$2"

case "$PROG" in
    demo|service|composite|monitor|security|api)
        ;;
    *)
        # 第一个参数不是程序名，按旧用法当成族名
        FAMILY="$PROG"
        PROG="demo"
        ;;
esac

# 业务层演示一次只跑一个族，all 视为“用配置里的当前族”
if [ "$PROG" = "service" ] && [ "$FAMILY" = "all" ]; then
    FAMILY=""
fi
if [ "$PROG" = "monitor" ] && [ "$FAMILY" = "all" ]; then
    FAMILY=""
fi
if [ "$PROG" = "security" ] && [ "$FAMILY" = "all" ]; then
    FAMILY=""
fi
if [ "$PROG" = "api" ] && [ "$FAMILY" = "all" ]; then
    FAMILY=""
fi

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
    echo "       请安装 Maven，或者用 IntelliJ IDEA 打开 pom.xml 直接运行"
    exit 1
fi

if [ "$PROG" = "composite" ]; then
    echo "[2/2] 运行组合模式客户端对比（不需要数据库）..."
    java -cp "$CP" com.rbac.demo.CompositeClient
    CODE=$?
elif [ "$PROG" = "monitor" ]; then
    if [ -z "$FAMILY" ]; then
        echo "[2/2] 运行实验四业务事件通知演示，按 db.properties 的 db.current ..."
        java -cp "$CP" com.rbac.demo.MonitorClient
    else
        echo "[2/2] 运行实验四业务事件通知演示，族 $FAMILY ..."
        java -cp "$CP" com.rbac.demo.MonitorClient "$FAMILY"
    fi
    CODE=$?
elif [ "$PROG" = "api" ]; then
    if [ -z "$FAMILY" ]; then
        echo "[2/2] 启动实验六 REST 服务，按 db.properties 的 db.current，端口 8080 ..."
        java -cp "$CP" com.rbac.web.WebServerMain
    else
        echo "[2/2] 启动实验六 REST 服务，族 $FAMILY，端口 8080 ..."
        java -cp "$CP" com.rbac.web.WebServerMain "$FAMILY" 8080
    fi
    CODE=$?
elif [ "$PROG" = "security" ]; then
    if [ -z "$FAMILY" ]; then
        echo "[2/2] 运行实验五 API 安全控制演示，按 db.properties 的 db.current ..."
        java -cp "$CP" com.rbac.demo.SecurityClient
    else
        echo "[2/2] 运行实验五 API 安全控制演示，族 $FAMILY ..."
        java -cp "$CP" com.rbac.demo.SecurityClient "$FAMILY"
    fi
    CODE=$?
elif [ "$PROG" = "service" ]; then
    if [ -z "$FAMILY" ]; then
        echo "[2/2] 运行实验三业务层演示，按 db.properties 的 db.current ..."
        java -cp "$CP" com.rbac.demo.BusinessClient
    else
        echo "[2/2] 运行实验三业务层演示，族 $FAMILY ..."
        java -cp "$CP" com.rbac.demo.BusinessClient "$FAMILY"
    fi
    CODE=$?
else
    if [ -z "$FAMILY" ] || [ "$FAMILY" = "all" ]; then
        echo "[2/2] 运行实验一演示，按 db.properties 的 db.current ..."
        java -cp "$CP" com.rbac.demo.DemoMain
    else
        echo "[2/2] 运行实验一演示，族 $FAMILY ..."
        java -cp "$CP" com.rbac.demo.DemoMain "$FAMILY"
    fi
    CODE=$?
fi

echo
if [ "$CODE" -eq 0 ]; then
    echo "[完成] 退出码 0"
else
    echo "[失败] 退出码 $CODE，请查看上面的输出"
    echo "       如果某个数据库连不上，可以试：./run.sh sqlite"
    echo "       跑实验三的业务层演示：./run.sh service sqlite"
    echo "       跑组合模式客户端对比：./run.sh composite"
    echo "       跑业务事件通知演示：./run.sh monitor sqlite"
    echo "       跑 API 安全控制演示：./run.sh security sqlite"
    echo "       启动实验六 REST 服务：./run.sh api sqlite"
fi
exit "$CODE"
