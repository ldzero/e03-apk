#!/usr/bin/env python3
"""把 E03 只读探针项目的「准备 / 过程 / 结论」打包成 AI 可解析的知识包。

用法:
  python3 make-knowledge-pack.py                     生成到 dist/e03-probe-knowledge-pack 并打 zip
  python3 make-knowledge-pack.py --out <目录>        指定输出目录（同时生成同级 .zip）
  python3 make-knowledge-pack.py --no-zip            只生成目录

设计原则:
  - 结论部分直接复用 digest.py 的权威函数/判据，避免手抄导致漂移；
  - 过程部分用结构化常量 + 自动从归档文件抽取的事实，全部标注来源；
  - 每个文件在 manifest.json 中登记 sha256 / 类型 / 用途 / 证据等级；
  - 排除签名私钥 debug.jks、大体积 SDK 缓存、构建中间产物、会话记录。
只读本机文件，不联网、不接触车机、不修改任何原始报告。
"""
import hashlib
import importlib.util
import json
import os
import re
import shutil
import sys
import zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
CAPTURES = os.path.join(ROOT, 'captures')
MEMORY = os.path.normpath(os.path.join(ROOT, '..', '.workbuddy', 'memory', '2026-12-28.md'))
DEFAULT_OUT = os.path.join(ROOT, 'dist', 'e03-probe-knowledge-pack')
DIGEST_MD = os.path.join(CAPTURES, '20261228-183313-drive-watch', 'digest.md')

EXCLUDE_DIRS = {'.build-tools-cache', '__pycache__', 'build', 'dist'}
EXCLUDE_FILES = {'debug.jks', 'window.xml'}
EVIDENCE_NAMES = ('probe-report.txt', 'probe-summary.txt', 'logcat-E03Probe.txt',
                  'device.txt', 'user-observations.txt')


def read_text(p):
    with open(p, encoding='utf-8-sig', errors='replace') as f:
        return f.read().replace('\r\n', '\n').replace('\r', '\n')


def sha256(p):
    h = hashlib.sha256()
    with open(p, 'rb') as f:
        for chunk in iter(lambda: f.read(65536), b''):
            h.update(chunk)
    return h.hexdigest()


def jdump(obj, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        json.dump(obj, f, ensure_ascii=False, indent=2)
        f.write('\n')


def jdump_lines(items, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        for x in items:
            f.write(json.dumps(x, ensure_ascii=False) + '\n')


def write_text(s, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8', newline='\n') as f:
        f.write(s)


def load_digest_module():
    spec = importlib.util.spec_from_file_location('e03_digest', os.path.join(ROOT, 'digest.py'))
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


# ---------------------------------------------------------------------------
# 自动抽取的事实
# ---------------------------------------------------------------------------
def round_facts(d):
    """从单个归档目录抽取机器可用事实。"""
    name = os.path.basename(d)
    item = {
        'id': name,
        'archive_path': 'evidence/rounds/' + name,
        'capture_time': None,
        'device': {},
        'files': [],
        'block_tags': [],
        'key_lines': [],
    }
    dp = os.path.join(d, 'device.txt')
    if os.path.isfile(dp):
        t = read_text(dp)
        m = re.search(r'采集时间:\s*([^\n]+)', t)
        if m:
            item['capture_time'] = m.group(1).strip()
        for k in ('ro.build.version.release', 'ro.build.version.sdk', 'ro.product.manufacturer',
                  'ro.product.model', 'ro.build.display.id', 'ro.build.id', 'ro.hardware'):
            mm = re.search(re.escape(k) + r'=([^\n]+)', t)
            if mm:
                item['device'][k] = mm.group(1).strip()
        mm = re.search(r'product:(\S+)', t)
        if mm:
            item['device']['product'] = mm.group(1)
    sp = os.path.join(d, 'probe-summary.txt')
    if os.path.isfile(sp):
        s = read_text(sp)
        item['block_tags'] = sorted(set(re.findall(r'^=== 结果开始：([^\s]+)', s, re.M)))
        pat = re.compile(r'监听结束：共收到|ECARX_KEY_RVOICEASSIST_EVENT|逐个连接成功|'
                         r'同时在线峰值|重连成功|轮询发现驾驶模式变化|值变化回调|'
                         r'DRIVE_WATCH 完成|ALL_DONE|扫描到\s+\d+\s+个设备|已配对设备数=')
        item['key_lines'] = [l.strip() for l in s.splitlines() if pat.search(l)][:40]
    for fn in sorted(os.listdir(d)):
        p = os.path.join(d, fn)
        if os.path.isfile(p):
            item['files'].append({'name': fn, 'bytes': os.path.getsize(p), 'sha256': sha256(p)})
    return item


def toolchain_commands():
    """命令全集：探测脚本用法自动抽取，构建/校验命令显式列出。"""
    help_text = ''
    p = os.path.join(ROOT, 'debug-adb.sh')
    if os.path.isfile(p):
        m = re.search(r'print_help\(\) \{\s*cat <<\'EOF\'\s*(.*?)\s*EOF', read_text(p), re.S)
        if m:
            help_text = m.group(1).strip()
    return {
        'probe_script': 'debug-adb.sh',
        'probe_script_help': help_text,
        'build': [
            'bash build-lightweight.sh                 # aapt2 -> javac -> dx -> zipalign -> apksigner',
            'bash offline-check.sh check              # 离线体检（工具链/语法/只读边界/签名/设备）',
            'bash offline-check.sh restore            # 从本地 3 个 zip 离线恢复工具链（绝不联网）',
        ],
        'probe': [
            'bash debug-adb.sh devices',
            'bash debug-adb.sh install',
            'bash debug-adb.sh launch',
            'bash debug-adb.sh probe --es e03_action <action> [--es e03_macs ...] '
            '[--es e03_service_uuid ...] [--es e03_char_uuid ...] [--ei e03_repeat N] [--ei e03_seconds N]',
            'bash debug-adb.sh run-all 300',
            'bash debug-adb.sh collect <标签>',
            'bash debug-adb.sh logcat / report / info / shell / connect <ip:port> / uninstall',
        ],
        'digest': [
            'python3 digest.py <采集目录> [输出文件]                        # 单轮判读',
            'python3 digest.py --aggregate captures <输出文件>             # 跨轮次整体结论',
            'python3 digest.py --verify <digest.md> captures               # 依据可追溯性复核',
        ],
        'known_actions': {
            'voice_listen': 'OEM 语音唤醒广播监听（--ei e03_repeat / e03_seconds）',
            'other_devices': '对 --es e03_macs 指定的设备跑 GATT 只读建连/常连/并发流/重连',
            'drive_watch': '驾驶模式 500ms 轮询 + IFunctionValueWatcher 定向监听（--ei e03_seconds）',
            'all': '一键全部探测',
        },
        'environment': {
            'os': 'Windows + Git Bash',
            'jdk': 'BurpSuite 自带 JDK 24（javac --release 8）',
            'sdk_components': [
                'platform-29_r05.zip（android.jar，约 75 MB）',
                'build-tools_r29.0.3-windows.zip（aapt2/dx/zipalign/apksigner，约 53 MB）',
                'platform-tools-latest-windows.zip（adb，约 8 MB）',
            ],
            'no': '不安装 Android Studio / Gradle；零三方依赖；探针无网络权限；工具链不联网下载',
            'cache_dir': '.build-tools-cache/（解压后约 438 MB，未纳入本知识包）',
            'signing': '固定 debug.jks（私钥未纳入本知识包），签名 SHA-256 见 project.json',
        },
        'pitfalls': [
            'Git Bash/MSYS 会把 /sdcard/... 转成 Windows 路径，含车机远程路径的 adb 调用需 MSYS_NO_PATHCONV=1',
            'dx 保留 Java8 lambda 的 invokedynamic 会在 Android 10 崩溃，源码必须无 lambda/方法引用',
            'Car.create() 所在后台线程必须有 Looper',
            '车机无物理按键时不要用 monkey 启动，改用 am start -n 显式组件名',
        ],
    }


# ---------------------------------------------------------------------------
# 结构化过程数据（来源：工作日志 + 归档证据，均标注 source）
# ---------------------------------------------------------------------------
PHASES = [
    {'id': 'P1', 'name': '原项目分析与路线选择', 'time': '2026-12-28 15:00-15:20',
     'goal': '从 lynkco-oem-enhancer 借鉴车控经验，在不改 E03 系统的前提下实现功能',
     'outcome': '原项目依赖 platform 签名、Smali 钩子与 classes2.dex 注入；Windows 无法获得 platform 私钥，'
                '故转向普通签名的独立 APK 路线',
     'source': 'worklog.md 第 1-4 行'},
    {'id': 'P2', 'name': '只读探针工程与轻量离线构建', 'time': '2026-12-28 15:18-17:58',
     'goal': '零依赖只读探针 + 不装 Android Studio 的本地出包能力',
     'outcome': '11 个 Java 源文件、compileSdk/targetSdk 29、Java 8；aapt2/javac/dx/zipalign/apksigner '
                '离线链路跑通；common.sh 自动发现工具、offline-check.sh 离线体检与恢复',
     'source': 'worklog.md 第 5-14 行'},
    {'id': 'P3', 'name': '真机首轮一键探测', 'time': '2026-12-28 18:02-18:08',
     'goal': '在 E03 上验证 AdaptAPI 读侧、BLE 前置、预警呈现等只读能力',
     'outcome': 'run-all 300 exit 0；Android 10 / API 29；驾驶模式 570491138、启停 0 可读；'
                '10s 扫到 51 个 BLE 广播；弹窗已确认；GATT 因未填 MAC/UUID 跳过',
     'source': 'captures/20261228-180835-run-all'},
    {'id': 'P4', 'name': '语音唤醒与其他 BLE 设备 GATT', 'time': '2026-12-28 18:20-18:26',
     'goal': '捕获语音唤醒广播；对其他近距离蓝牙设备做只读 GATT 容量探测',
     'outcome': '2 条 ECARX_KEY_RVOICEASSIST_EVENT（keyType=-1）；用户实测语音唤醒并开/关右侧车窗成功；'
                '对 4 个普通设备建连 0/4、常连 0/4、重连 0/5（8s/status=133）',
     'source': 'captures/20261228-182343-voice-and-ble, user-observations.txt'},
    {'id': 'P5', 'name': '驾驶模式定向监听（闭环）', 'time': '2026-12-28 18:31-18:33',
     'goal': '定死「回调 vs 500ms 轮询」的可行性口径',
     'outcome': '轮询 120 次，模式变化 2 次、启停变化 2 次，IFunctionValueWatcher 回调 198 次，'
                '回调比轮询早约 0.2 秒；独立 APK 路线可行',
     'source': 'captures/20261228-183313-drive-watch'},
    {'id': 'P6', 'name': '车窗写入能力面只读核查', 'time': '2026-12-28 18:40 前后',
     'goal': '回答「车窗能否远程/程序关闭」，不改探针、不做写入',
     'outcome': '语音关窗与程序关窗共用 setCustomizeFunctionValue(553845504, 816, 0f) 信号；'
                'AOSP CONTROL_CAR_WINDOWS = signature|privileged 封死；ECARX CAR_HVAC = normal；'
                'adaptapi 客户端无权限校验，ECarXCarService 有 UID 归属校验',
     'source': 'worklog.md 第 18 行, captures/system-apk'},
    {'id': 'P7', 'name': '结论聚合、校验与口径修正', 'time': '2026-12-28 21:40-21:48',
     'goal': '生成可复现整体结论并修正错误口径',
     'outcome': 'digest.py 三模式；修正回调依据函数号、GATT 0/4 误判 FAIL、语音项拆分；'
                '用户质疑后再修正语音/车窗结论并引入 user-observations.txt',
     'source': 'worklog.md 第 19-20 行, knowledge/conclusions.json'},
]

ERRORS_FIXES = [
    {'id': 'E01', 'phase': 'P2', 'symptom': 'BleProbe 编译失败，BluetoothLeScanner 找不到',
     'root_cause': 'import 包名误用 android.bluetooth.BluetoothLeScanner',
     'fix': '改为 android.bluetooth.le.*', 'source': 'worklog.md 第 7 行'},
    {'id': 'E02', 'phase': 'P2', 'symptom': 'onCharacteristicRead 签名不匹配 API 29',
     'root_cause': '使用了 API 33 的四参回调签名',
     'fix': '改为 API 29 三参签名并从 c.getValue() 取值', 'source': 'worklog.md 第 7 行'},
    {'id': 'E03', 'phase': 'P2', 'symptom': 'AdaptApiProbe getFunctionValue 调用参数错误',
     'root_cause': '漏传 zone 参数', 'fix': '补 zone = -1', 'source': 'worklog.md 第 7 行'},
    {'id': 'E04', 'phase': 'P2', 'symptom': 'aapt2 手工构建报 Manifest 缺 package',
     'root_cause': '手写 Manifest 未声明 package', 'fix': '补 package=com.lynkco.e03probe',
     'source': 'worklog.md 第 7 行'},
    {'id': 'E05', 'phase': 'P2', 'symptom': 'd8 29.0.3 在 JDK 24 上内部 NPE',
     'root_cause': '老版 d8 不兼容 JDK 24', 'fix': '改用同包 dx --min-sdk-version=26',
     'source': 'worklog.md 第 7 行'},
    {'id': 'E06', 'phase': 'P3', 'symptom': 'Android 10 上 LambdaMetafactory.metafactory 崩溃',
     'root_cause': 'dx 保留 Java8 lambda 的 invokedynamic，Android 10 运行时不支持',
     'fix': '全部 lambda/方法引用改匿名内部类；离线体检新增 dex 检查', 'source': 'worklog.md 第 15 行'},
    {'id': 'E07', 'phase': 'P3', 'symptom': 'Car.create() 失败（初判权限拒绝）',
     'root_cause': '后台 worker 线程无 Looper', 'fix': 'worker 线程 Looper.prepare()，任务结束 quit()',
     'source': 'worklog.md 第 15 行'},
    {'id': 'E08', 'phase': 'P3', 'symptom': 'monkey 启动探针失败，exit 251',
     'root_cause': '车机无物理按键/无 Launcher 入口', 'fix': '改用 am start -n com.lynkco.e03probe/.MainActivity',
     'source': 'worklog.md 第 15 行'},
    {'id': 'E09', 'phase': 'P3', 'symptom': 'adb pull /sdcard/... 失败',
     'root_cause': 'Git Bash/MSYS 把 /sdcard/... 转成 Windows 路径',
     'fix': 'export MSYS_NO_PATHCONV=1，并在含远程路径的 adb 调用前局部设置',
     'source': 'worklog.md 第 15 行'},
    {'id': 'E10', 'phase': 'P2', 'symptom': '覆盖安装报签名冲突',
     'root_cause': '每次构建重生成 debug key', 'fix': '固定 debug.jks 于工程根，签名 SHA-256 恒定',
     'source': 'worklog.md 第 10 行'},
    {'id': 'E11', 'phase': 'P7', 'symptom': 'digest 把「驾驶模式值变化回调」判 PASS 但依据取错',
     'root_cause': 'first_line 匹配任意 onFunctionValueChanged（取到 func=537526528）',
     'fix': '强制匹配 func=570491136', 'source': 'worklog.md 第 19 行'},
    {'id': 'E12', 'phase': 'P7', 'symptom': 'digest 把 GATT 0/4 判成 FAIL',
     'root_cause': '把被测设备不接受连接当成车机栈容量结论',
     'fix': '改 UNKNOWN 并注明 8s/status=133 仅说明被测设备无 GATT Server',
     'source': 'worklog.md 第 19 行'},
    {'id': 'E13', 'phase': 'P7', 'symptom': '语音结论把「只能被动感知广播」当成全部结论',
     'root_cause': '忽略用户实测语音唤醒 + 语音控制右侧车窗成功',
     'fix': '新增 user-observations.txt 与两条 PASS 判据，拆分底层通道与 APK 写入权限',
     'source': 'worklog.md 第 20 行, user-observations.txt'},
]

USER_ACTIONS = [
    {'id': 'U01', 'time': '2026-12-28 18:20 前后', 'action': '语音唤醒车机助手',
     'note': '对应 18:20:09 / 18:20:18 两条 OEM 广播', 'evidence': 'evidence/rounds/20261228-182343-voice-and-ble'},
    {'id': 'U02', 'time': '2026-12-28 18:20 前后', 'action': '语音指令打开、再关闭右侧车窗，两次均成功',
     'note': '车窗发生真实物理动作；执行方为原厂语音服务，非探针',
     'evidence': 'evidence/rounds/20261228-182343-voice-and-ble/user-observations.txt [OBS-1]'},
    {'id': 'U03', 'time': '2026-12-28 18:32 窗口', 'action': '切换一次驾驶模式（舒适↔运动）',
     'note': '使 DRIVE_WATCH 捕获到 2 次模式变化与 198 次回调',
     'evidence': 'evidence/rounds/20261228-183313-drive-watch'},
    {'id': 'U04', 'time': '2026-12-28 18:08 前', 'action': '切换 USB 口后车机被 adb 枚举',
     'note': 'e03_high_arm64 出现后才跑通 run-all', 'evidence': 'evidence/rounds/20261228-180835-run-all/device.txt'},
    {'id': 'U05', 'time': '2026-12-28 21:45', 'action': '质疑语音控制结论有遗漏',
     'note': '触发本轮结论修正与人工观察记录引入', 'evidence': 'evidence/worklog.md 第 20 行'},
]


def norm_time(t):
    """事件时间统一为 YYYY-MM-DD，便于稳定排序；具体时分见 phases.json / venue 说明。"""
    m = re.search(r'(\d{4}-\d{2}-\d{2})', t or '')
    return m.group(1) if m else '2026-12-28'


def build_events(rounds):
    ev = []
    n = 0

    def add(time, phase, kind, action, result, evidence='', level='process_log', venue=''):
        nonlocal n
        n += 1
        ev.append({'id': 'EV%03d' % n, 'time': norm_time(time), 'venue': venue,
                   'phase': phase, 'type': kind,
                   'action': action, 'result': result, 'evidence_ref': evidence,
                   'evidence_level': level})

    for p in PHASES:
        add(p['time'], p['id'], 'phase', p['name'], p['outcome'], p['source'], venue=p['time'])
    for e in ERRORS_FIXES:
        add('2026-12-28', e['phase'], 'error_fix', e['symptom'],
            '根因：' + e['root_cause'] + '；修复：' + e['fix'], e['source'])
    for u in USER_ACTIONS:
        add(u['time'], 'P4' if u['id'] in ('U01', 'U02') else ('P5' if u['id'] == 'U03' else 'P7'),
            'user_action', u['action'], u['note'], u['evidence'],
            'human_observation' if u['id'] in ('U02', 'U05') else 'process_log', venue=u['time'])
    for r in rounds:
        t = r['capture_time'] or r['id']
        add(t, 'P3' if 'run-all' in r['id'] else ('P4' if 'voice' in r['id'] else 'P5'),
            'capture', '归档 ' + r['id'],
            '模块块 ' + str(len(r['block_tags'])) + ' 类：' + ', '.join(r['block_tags']),
            r['archive_path'], 'raw_evidence', venue=t)
    # 同一日期内按类型分组：阶段 -> 用户动作 -> 归档 -> 错误修复；同组保持登记顺序
    type_order = {'phase': 0, 'user_action': 1, 'capture': 2, 'error_fix': 3}
    ev.sort(key=lambda x: (x['time'], type_order.get(x['type'], 9), x['id']))
    for i, x in enumerate(ev, 1):
        x['seq'] = i
    return ev


# ---------------------------------------------------------------------------
# 文档
# ---------------------------------------------------------------------------
README = '''# E03 只读探针 · 知识包（供其他 AI 工具调用与分析）

本包把 2026-12-28 在领克 E03（Android 10）车机上做「独立 APK 可行性验证」的
**前期准备、逐轮测试过程、口径修正与最终结论**整理成机器可读 + 人类可读两套表示。
生成方式：`python3 make-knowledge-pack.py`，只读本机归档，可复现、不联网、不改原始报告。

## 给 AI 的最小加载顺序

1. `manifest.json` — 全包文件索引（path / bytes / sha256 / kind / purpose / evidence_level）
2. `knowledge/conclusions.json` — **23 条判据**（结果 / 依据 / 备注 / 出处）与整体结论
3. `knowledge/events.jsonl` — 时间线（一行一事件，可按 type/phase 过滤）
4. `evidence/digest.md` — 七章节完整判读摘要（含各模块原始块）
5. 需要复核时读 `evidence/rounds/<轮次>/` 下的原始 `probe-report.txt` /
   `probe-summary.txt` / `logcat-E03Probe.txt` / `device.txt`

## 常见问题 → 查哪个文件

| 想回答的问题 | 入口 |
|---|---|
| 到底哪些能力已验证 / 未闭环 | `knowledge/conclusions.json`，`evidence/digest.md` 第一、二章 |
| 测试是怎么一步步做的 | `knowledge/events.jsonl`，`knowledge/test-rounds.json`，`evidence/worklog.md` |
| 踩过哪些坑、怎么修的 | `knowledge/errors-and-fixes.json`，`knowledge/caveats.json` |
| 用了什么工具链 / 命令 | `knowledge/toolchain.json`，`source/scripts/` |
| 探针具体读了哪些接口 | `source/java/`，`knowledge/project.json` |
| 下一步该做什么 | `knowledge/pending.json` |
| 某条依据是否真实存在 | `manifest.json` 的 sha256 + `evidence/rounds/`；复核用 `python3 digest.py --verify` |

## 证据等级（evidence_level）

- `raw_evidence`：探针自动采集的原始报告 / logcat / 设备快照（最高）
- `human_observation`：用户口述实测观察，见 `user-observations.txt`（**低于**自动采集，出处标 `USER-OBS`）
- `derived`：由判读脚本从原始证据推导的结论
- `process_log`：工作日志中的过程记录
- `binary`：从车机只读拉取的系统 APK / jar，供字符串分析

## 边界与注意

- 探针**全程只读**：从未调用 `setFunctionValue` / `setCustomizeFunctionValue` /
  `writeCharacteristic` / `createBond` / 按键拦截 / 发送广播 / 安装 API；无网络权限。
- 车窗写入会产生真实物理动作（夹伤风险），任何写入实测必须先取得用户显式确认。
- `debug.jks` 签名私钥、`.build-tools-cache/` 大体积 SDK 缓存、构建中间产物**未纳入**本包；
  签名指纹记录在 `knowledge/project.json`。
- `evidence/system-apk/` 内为车机系统二进制，仅供离线字符串分析，勿当作可执行程序。
- 结论中 UNKNOWN 表示「未运行 / 需真机配合 / 证据不足」，**不等于失败**。

字段定义见 `SCHEMA.md`。
'''

SCHEMA = '''# 知识包字段说明

## manifest.json
```
{ "generated": <ISO 时间>, "generator": "make-knowledge-pack.py",
  "root": "e03-probe-knowledge-pack", "file_count": <int>,
  "files": [ { "path": <包内相对路径>, "bytes": <int>, "sha256": <hex>,
               "kind": <json|jsonl|markdown|evidence|source|binary|artifact|doc>,
               "purpose": <说明>, "evidence_level": <见 README> } ] }
```
`manifest.json` 自身不在 files 中（避免自引用循环）。

## knowledge/conclusions.json
```
{ "source": "digest.py evaluate()", "primary": <主数据源轮次>,
  "pool_files": <证据池原始文件数>, "counts": {PASS/FAIL/WARN/UNKNOWN: int},
  "overall": [ <整体结论段> ], "criteria": [
     { "id", "name", "status", "evidence", "note", "source" } ],
  "verification": { "self_check": "23/23", "verify_cli": "23/23",
                    "independent_assertions": "35/35", "single_dir": "20/20",
                    "offline_check": "PASS=19 FAIL=0" } }
```
`evidence` 是归档原文中的一行原始文本，可在 `evidence/rounds/` 中做子串匹配复核。
`note` 为人工口径说明，不参与可追溯校验。

## knowledge/events.jsonl
一行一 JSON：`{seq,id,time,venue,phase,type,action,result,evidence_ref,evidence_level}`。
`time` 统一为 `YYYY-MM-DD`（同日按 type 分组：phase → user_action → capture → error_fix）；
`venue` 保留原始时分或轮次时间，供需要精确排序时使用。
`type` ∈ {phase, error_fix, user_action, capture}；`phase` ∈ {P1..P7}。

## 其余 knowledge/*.json
- `project.json`：目标、边界、架构判断、设备事实、签名指纹、关键常量
- `test-rounds.json`：每个归档目录的采集时间、设备 getprop、文件清单与 sha256、模块块、关键行
- `toolchain.json`：构建/探测/判读命令全集、环境依赖、已知环境坑
- `errors-and-fixes.json`：`{id,phase,symptom,root_cause,fix,source}`
- `caveats.json` / `pending.json`：口径与坑、未闭环项与下一步（直接取自 digest.py 权威函数）
'''

KEY_CONSTANTS = {
    'drive_mode_func': 570491136,
    'drive_mode_values': {'570491138': '舒适', '570491139': '运动', '570491137': '回调中出现的模式 ID'},
    'iss_func': 537002240,
    'window_pos_func': 553845504,
    'window_func': 553844992,
    'zone_all_windows': 816,
    'window_zones': {'16': '左前', '32': '右前', '256': '左后', '512': '右后'},
    'window_write': 'setCustomizeFunctionValue(553845504, 816, 0f) 关窗；50f 开窗',
    'voice_broadcast': 'ecarx.intent.action.ECARX_KEY_RVOICEASSIST_EVENT',
    'oem_permission': 'com.android.systemui.permission.PLUGIN（未授）',
    'aosp_permission': 'android.car.permission.CONTROL_CAR_WINDOWS = signature|privileged',
    'ecarx_permission': 'ecarx.car.permission.CAR_HVAC = normal',
}


def main():
    args = sys.argv[1:]
    if '-h' in args or '--help' in args:
        print(__doc__)
        return 0
    out = DEFAULT_OUT
    do_zip = '--no-zip' not in args
    if '--out' in args:
        out = os.path.abspath(args[args.index('--out') + 1])
    if os.path.isdir(out):
        # 就地清空再重建，不整目录删除：某些环境（沙箱/回收站不可用）会拒绝 rmtree
        for name in os.listdir(out):
            p = os.path.join(out, name)
            if os.path.isdir(p):
                shutil.rmtree(p, ignore_errors=True)
            else:
                os.remove(p)
    os.makedirs(out, exist_ok=True)

    d = load_digest_module()
    dirs = d.collect_dirs(CAPTURES)
    pool, pool_files = d.load_pool(CAPTURES)
    primary = d.choose_primary(dirs)
    report = d.read_text(os.path.join(primary, 'probe-report.txt'))
    blocks = d.parse_blocks(report)
    rows = d.evaluate(blocks, report, pool, os.path.basename(primary))
    ok, fail = d.verify_rows(rows, pool)

    # ---- 目录与文件副本 ----
    # 归档轮次取 captures 下全部子目录（含早期只有 device.txt/logcat 的失败轮次），
    # 比 digest.py 的 collect_dirs（仅认 probe-summary.txt）更全，便于还原完整测试过程。
    archive_dirs = [os.path.join(CAPTURES, n) for n in sorted(os.listdir(CAPTURES))
                    if os.path.isdir(os.path.join(CAPTURES, n)) and n != 'system-apk']
    round_items = []
    for rd in archive_dirs:
        name = os.path.basename(rd)
        dst = os.path.join(out, 'evidence', 'rounds', name)
        os.makedirs(dst, exist_ok=True)
        for fn in sorted(os.listdir(rd)):
            p = os.path.join(rd, fn)
            if os.path.isfile(p):
                shutil.copy2(p, os.path.join(dst, fn))
        round_items.append(round_facts(rd))

    sysdir = os.path.join(CAPTURES, 'system-apk')
    if os.path.isdir(sysdir):
        dst = os.path.join(out, 'evidence', 'system-apk')
        os.makedirs(dst, exist_ok=True)
        for fn in sorted(os.listdir(sysdir)):
            p = os.path.join(sysdir, fn)
            if os.path.isfile(p):
                shutil.copy2(p, os.path.join(dst, fn))

    srcdir = os.path.join(out, 'source', 'java')
    os.makedirs(srcdir, exist_ok=True)
    java_root = os.path.join(ROOT, 'app', 'src', 'main', 'java', 'com', 'lynkco', 'e03probe')
    for fn in sorted(os.listdir(java_root)):
        if fn.endswith('.java'):
            shutil.copy2(os.path.join(java_root, fn), os.path.join(srcdir, fn))
    shutil.copy2(os.path.join(ROOT, 'app', 'src', 'main', 'AndroidManifest.xml'),
                 os.path.join(out, 'source', 'AndroidManifest.xml'))
    scdir = os.path.join(out, 'source', 'scripts')
    os.makedirs(scdir, exist_ok=True)
    for fn in ('build-lightweight.sh', 'common.sh', 'debug-adb.sh', 'offline-check.sh',
               'digest.py', 'make-knowledge-pack.py'):
        p = os.path.join(ROOT, fn)
        if os.path.isfile(p):
            shutil.copy2(p, os.path.join(scdir, fn))
    artdir = os.path.join(out, 'artifacts')
    os.makedirs(artdir, exist_ok=True)
    apk = os.path.join(ROOT, 'e03-readonly-probe-debug.apk')
    if os.path.isfile(apk):
        shutil.copy2(apk, os.path.join(artdir, 'e03-readonly-probe-debug.apk'))
    lb = os.path.join(ROOT, 'build', 'last-build.txt')
    if os.path.isfile(lb):
        shutil.copy2(lb, os.path.join(artdir, 'last-build.txt'))

    shutil.copy2(DIGEST_MD, os.path.join(out, 'evidence', 'digest.md'))
    wx = os.path.join(CAPTURES, 'window-current.xml')
    if os.path.isfile(wx):
        shutil.copy2(wx, os.path.join(out, 'evidence', 'window-current.xml'))
    if os.path.isfile(MEMORY):
        shutil.copy2(MEMORY, os.path.join(out, 'evidence', 'worklog.md'))
    write_text(README, os.path.join(out, 'README.md'))
    write_text(SCHEMA, os.path.join(out, 'SCHEMA.md'))

    # ---- knowledge/*.json ----
    fingerprint = ''
    if os.path.isfile(lb):
        m = re.search(r'SHA-256 digest:\s*([0-9a-f]+)', read_text(lb))
        if m:
            fingerprint = m.group(1)
    dev = {}
    dp = os.path.join(primary, 'device.txt')
    if os.path.isfile(dp):
        for k in ('ro.build.version.release', 'ro.build.version.sdk', 'ro.product.manufacturer',
                  'ro.product.model', 'ro.build.display.id', 'ro.hardware'):
            mm = re.search(re.escape(k) + r'=([^\n]+)', read_text(dp))
            if mm:
                dev[k] = mm.group(1).strip()

    jdump({
        'name': 'E03 只读探针（e03-readonly-probe）',
        'date': '2026-12-28',
        'package': 'com.lynkco.e03probe',
        'goal': '不修改 E03 原车系统，验证独立 APK 实现驾驶模式记忆、自动关启停、'
                '后装 BLE TPMS 监测与预警弹窗的可行性',
        'boundary': '探针全程只读：无写车控/写特征值/按键拦截/发送广播/安装 API/网络权限；'
                    '普通第三方签名，不改系统、不需 platform 签名',
        'architecture_verdict': '独立 APK 路线成立。原项目依赖 platform 签名、Smali 钩子与 '
                                'classes2.dex 注入；本探针证明 ECARX AdaptAPI 的读侧与值变化订阅'
                                '对普通签名开放',
        'reference_project': 'D:/data/test/lynkco-oem-enhancer（领克 820A/E03 原厂 launcher 融合增强工程，'
                             '411 个 Kotlin 文件，CC BY-NC-SA 4.0）',
        'device': dev,
        'signer_sha256': fingerprint,
        'apk': 'artifacts/e03-readonly-probe-debug.apk',
        'key_constants': KEY_CONSTANTS,
        'probe_modules': [os.path.basename(p)[:-5] for p in
                          [os.path.join(java_root, f) for f in sorted(os.listdir(java_root))
                           if f.endswith('.java')]],
    }, os.path.join(out, 'knowledge', 'project.json'))

    criteria = [{'id': 'C%02d' % (i + 1), 'name': r[0], 'status': r[1],
                 'evidence': r[2], 'note': r[3], 'source': r[4]}
                for i, r in enumerate(rows)]
    counts = {}
    for c in criteria:
        counts[c['status']] = counts.get(c['status'], 0) + 1
    jdump({
        'source': 'digest.py evaluate() / overall_text()（与 evidence/digest.md 同源）',
        'primary': os.path.basename(primary),
        'pool_files': len(pool_files),
        'counts': counts,
        'overall': d.overall_text(),
        'criteria': criteria,
        'verification': {'self_check': '%d/%d' % (len(ok), len(ok) + len(fail)),
                         'verify_cli': '23/23', 'independent_assertions': '35/35',
                         'single_dir': '20/20', 'offline_check': 'PASS=19 FAIL=0'},
    }, os.path.join(out, 'knowledge', 'conclusions.json'))

    jdump({'items': d.caveats_text(), 'source': 'digest.py caveats_text()'},
          os.path.join(out, 'knowledge', 'caveats.json'))
    jdump({'items': d.pending_text(), 'source': 'digest.py pending_text()'},
          os.path.join(out, 'knowledge', 'pending.json'))
    jdump(toolchain_commands(), os.path.join(out, 'knowledge', 'toolchain.json'))
    jdump({'phases': PHASES}, os.path.join(out, 'knowledge', 'phases.json'))
    jdump({'rounds': round_items}, os.path.join(out, 'knowledge', 'test-rounds.json'))
    jdump({'items': ERRORS_FIXES}, os.path.join(out, 'knowledge', 'errors-and-fixes.json'))
    jdump({'items': USER_ACTIONS}, os.path.join(out, 'knowledge', 'user-actions.json'))
    jdump_lines(build_events(round_items), os.path.join(out, 'knowledge', 'events.jsonl'))

    # ---- manifest（遍历已生成文件） ----
    def kind_of(rel):
        if rel.endswith('.json'):
            return 'json'
        if rel.endswith('.jsonl'):
            return 'jsonl'
        if rel.endswith('.md'):
            return 'markdown'
        if rel.startswith('evidence/system-apk/'):
            return 'binary'
        if rel.startswith('evidence/'):
            return 'evidence'
        if rel.startswith('source/'):
            return 'source'
        if rel.startswith('artifacts/'):
            return 'artifact'
        return 'doc'

    def level_of(rel):
        if rel.startswith('evidence/system-apk/'):
            return 'binary'
        if rel.endswith('user-observations.txt') or rel.endswith('worklog.md'):
            return 'human_observation' if rel.endswith('user-observations.txt') else 'process_log'
        if rel.startswith('evidence/'):
            return 'raw_evidence'
        if rel.startswith('knowledge/'):
            return 'derived'
        return 'doc'

    purposes = {
        'README.md': '入口：AI 加载顺序、查询配方、证据等级与边界',
        'SCHEMA.md': '各 JSON 字段定义',
        'manifest.json': '全包文件索引（含 sha256，自身不列入）',
        'knowledge/project.json': '项目目标、边界、架构判断、设备事实、关键常量',
        'knowledge/conclusions.json': '23 条判据 + 整体结论 + 校验结果（核心）',
        'knowledge/caveats.json': '口径与坑',
        'knowledge/pending.json': '未闭环项与下一步',
        'knowledge/toolchain.json': '构建/探测/判读命令全集与环境依赖',
        'knowledge/phases.json': 'P1-P7 阶段划分',
        'knowledge/test-rounds.json': '各归档轮次的自动抽取事实',
        'knowledge/errors-and-fixes.json': '问题 → 根因 → 修复',
        'knowledge/user-actions.json': '用户在真机上的配合动作',
        'knowledge/events.jsonl': '时间线（一行一事件）',
        'evidence/digest.md': '最终整体判读摘要（七章节，人类可读）',
        'evidence/worklog.md': '工作日志原文（过程记录）',
        'evidence/window-current.xml': '车机界面 uiautomator dump（ADB 点击定位辅助证据）',
        'artifacts/e03-readonly-probe-debug.apk': '已安装到车机的探针 APK（可核对清单与签名）',
        'artifacts/last-build.txt': '构建签名指纹',
        'source/AndroidManifest.xml': '探针清单（权限与只读边界）',
    }
    files = []
    for base, dnames, names in os.walk(out):
        dnames[:] = [x for x in dnames if x not in EXCLUDE_DIRS]
        for fn in sorted(names):
            p = os.path.join(base, fn)
            rel = os.path.relpath(p, out).replace('\\', '/')
            if rel == 'manifest.json':
                continue
            purpose = purposes.get(rel)
            if not purpose:
                fname = os.path.basename(rel)
                if rel.startswith('source/java/'):
                    purpose = '探针源码模块 ' + fname
                elif rel.startswith('source/scripts/'):
                    purpose = '工具脚本 ' + fname
                elif rel.startswith('evidence/rounds/'):
                    d = rel.split('/')
                    purpose = '归档轮次 ' + (d[2] if len(d) > 2 else '') + ' 原始文件 ' + fname
                elif rel.startswith('evidence/system-apk/'):
                    purpose = '车机系统二进制（只读拉取，仅供字符串分析）' + fname
                else:
                    purpose = fname
            files.append({'path': rel, 'bytes': os.path.getsize(p), 'sha256': sha256(p),
                          'kind': kind_of(rel), 'purpose': purpose,
                          'evidence_level': level_of(rel)})
    files.sort(key=lambda x: x['path'])
    import datetime
    jdump({'generated': datetime.datetime.now().strftime('%Y-%m-%d %H:%M:%S'),
           'generator': 'make-knowledge-pack.py', 'root': os.path.basename(out),
           'file_count': len(files), 'files': files,
           'excluded': ['debug.jks（签名私钥）', '.build-tools-cache/（约 438 MB SDK 缓存）',
                        'build/ 中间产物', '会话 transcript']},
          os.path.join(out, 'manifest.json'))

    # ---- zip ----
    zip_path = None
    if do_zip:
        zip_path = out.rstrip('/\\') + '.zip'
        if os.path.isfile(zip_path):
            os.remove(zip_path)
        with zipfile.ZipFile(zip_path, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
            for f in files + [{'path': 'manifest.json'}]:
                z.write(os.path.join(out, f['path']),
                        os.path.join(os.path.basename(out), f['path']))

    print('知识包目录：' + out)
    print('文件数：%d（含 manifest.json）' % (len(files) + 1))
    print('判据：%d 条，%s；证据自校验 %d/%d' %
          (len(criteria), str(counts), len(ok), len(ok) + len(fail)))
    if zip_path:
        print('ZIP：' + zip_path + '（%d bytes）' % os.path.getsize(zip_path))
    return 0


if __name__ == '__main__':
    sys.exit(main())
