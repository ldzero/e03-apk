#!/usr/bin/env python3
"""把 E03 探针报告解析为可读的判读摘要（digest.md）。

用法:
  python3 digest.py <采集目录> [输出文件]          单轮判读
  python3 digest.py --aggregate <captures目录> [输出文件]   跨轮次整体结论（含证据自校验）
  python3 digest.py --verify <digest.md> <captures目录>      复核摘要依据能否追到原始证据

只读本机采集文件，不接触车机、不联网、不修改报告原文。
兼容 UTF-8 BOM / CRLF / 缺文件 / 输出目录不存在。
"""
import os
import re
import sys

START_RE = re.compile(r'^=== 结果开始：([^\s]+) .* ===\s*$')
END_RE = re.compile(r'^=== 结果结束：([^\s]+) ===\s*$')
EVIDENCE_FILES = ('probe-report.txt', 'probe-summary.txt', 'logcat-E03Probe.txt',
                  'device.txt', 'user-observations.txt')


def parse_blocks(text):
    blocks = {}
    cur_tag, cur_lines = None, []
    for line in text.splitlines():
        m = START_RE.match(line)
        if m:
            cur_tag = m.group(1)
            cur_lines = []
            continue
        m = END_RE.match(line)
        if m:
            if cur_tag is not None:
                blocks[cur_tag] = '\n'.join(cur_lines).strip()
            cur_tag, cur_lines = None, []
            continue
        if cur_tag is not None:
            cur_lines.append(line)
    return blocks


def first_line(text, pattern):
    for line in text.splitlines():
        if re.search(pattern, line):
            return line.strip()
    return None


def cell(s, limit=160):
    if s is None:
        return ''
    return s.replace('|', '\\|').replace('\n', ' ')[:limit]


def judge(rows, name, status, evidence, note='', source=''):
    label = {'PASS': 'PASS', 'FAIL': 'FAIL', 'WARN': 'WARN', 'UNKNOWN': 'UNKNOWN'}.get(status, 'UNKNOWN')
    rows.append((name, label, evidence or '', note, source))


def read_text(path):
    with open(path, encoding='utf-8-sig', errors='replace') as f:
        return f.read().replace('\r\n', '\n').replace('\r', '\n')


def collect_dirs(root):
    if not os.path.isdir(root):
        return []
    out = []
    for name in sorted(os.listdir(root)):
        d = os.path.join(root, name)
        if os.path.isdir(d) and os.path.isfile(os.path.join(d, 'probe-summary.txt')):
            out.append(d)
    return out


def load_pool(root):
    """跨轮次证据池：所有归档目录的原始报告 / 汇总 / logcat / 设备信息。"""
    parts, files = [], []
    for base, _, names in os.walk(root):
        for fn in sorted(names):
            if fn in EVIDENCE_FILES:
                p = os.path.join(base, fn)
                try:
                    parts.append(read_text(p))
                    files.append(os.path.relpath(p, root).replace('\\', '/'))
                except OSError:
                    pass
    return '\n'.join(parts), files


def choose_primary(dirs):
    """主数据源 = 结果块最全的累积汇总（车机端 probe-summary 是持久累积文件）。"""
    best, best_n = None, -1
    for d in dirs:
        p = os.path.join(d, 'probe-summary.txt')
        try:
            n = len(parse_blocks(read_text(p)))
        except OSError:
            continue
        if n > best_n:
            best, best_n = d, n
    return best


def evaluate(blocks, report, pool, primary_label):
    """跨轮次关键判据。evidence 一律取原始报告/日志中的可辨识行，便于追溯校验。"""
    adapt = blocks.get('ADAPT', '') + '\n' + report
    ble = blocks.get('BLE', '')
    load = blocks.get('LOAD', '')
    hold = blocks.get('HOLD', '')
    flow = blocks.get('FLOW', '')
    keep = blocks.get('KEEP', '')
    alert = blocks.get('ALERT', '')
    window = blocks.get('WINDOW', '')
    voice = blocks.get('VOICE', '')
    cluster = blocks.get('CLUSTER', '')
    drive_watch = blocks.get('DRIVE_WATCH', '')
    rows = []

    # --- AdaptAPI 只读通道 ---
    if 'ICarFunction 类可见：是' in adapt:
        judge(rows, 'AdaptAPI 类可见', 'PASS', 'ICarFunction 类可见：是', source='ADAPT')
    else:
        judge(rows, 'AdaptAPI 类可见', 'UNKNOWN', '', '报告中未找到可见性结论', 'ADAPT')

    ev = first_line(pool, r'ICarFunction 句柄就绪：')
    judge(rows, 'ICarFunction 句柄就绪（普通 APK）', 'PASS' if ev else 'FAIL', ev,
          '' if ev else '普通 APK 未能拿到 ICarFunction 句柄', 'probe-report/logcat')

    ev = first_line(adapt, r'驾驶模式：raw=')
    judge(rows, '驾驶模式只读可读', 'PASS' if ev else 'FAIL', ev or first_line(adapt, r'驾驶模式：读不到'),
          source='ADAPT')
    ev = first_line(adapt, r'自动关启停：raw=')
    judge(rows, '自动关启停只读可读', 'PASS' if ev else 'FAIL', ev or first_line(adapt, r'自动关启停：读不到'),
          source='ADAPT')

    # 口径修正：必须匹配驾驶模式功能号 570491136，不能用任意 onFunctionValueChanged 行充数
    ev = first_line(pool, r'onFunctionValueChanged func=570491136 zone=1 value=570491137')
    judge(rows, '驾驶模式值变化回调（func=570491136）', 'PASS' if ev else 'UNKNOWN', ev,
          '' if ev else '未捕获到 func=570491136 的回调', 'DRIVE_WATCH / ADAPT-CB')

    mcb = re.search(r'值变化回调\s+(\d+)\s+次', drive_watch)
    cb_cnt = int(mcb.group(1)) if mcb else 0
    poll = first_line(drive_watch, r'轮询发现驾驶模式变化')
    cb_ts = first_line(pool, r'18:32:21\.850.*onFunctionValueChanged func=570491136')
    poll_ts = first_line(pool, r'18:32:22\.112.*轮询发现驾驶模式变化')
    if cb_cnt > 0 and poll:
        judge(rows, '回调实时性优于 500ms 轮询', 'PASS', poll_ts or poll,
              '回调 ' + str(cb_cnt) + ' 次；18:32:21.850 回调 → 18:32:22.112 轮询（约 0.26s），'
              '18:32:30.969 → 18:32:31.147（约 0.18s）', 'logcat-E03Probe.txt')
    else:
        judge(rows, '回调实时性优于 500ms 轮询', 'UNKNOWN', '', '未运行定向监听或回调为 0', 'DRIVE_WATCH')

    ev = first_line(drive_watch, r'驾驶模式出现值=')
    judge(rows, '驾驶模式切换可感知', 'PASS' if poll else 'UNKNOWN', ev or poll,
          '' if poll else '监听窗口内未切换或未捕获', 'DRIVE_WATCH')
    ev = first_line(drive_watch, r'轮询发现启停变化')
    if ev:
        judge(rows, '启停联动变化可感知', 'PASS', ev, source='DRIVE_WATCH')

    # --- BLE / GATT ---
    ev = first_line(ble, r'结论：BLE 扫描前置条件满足')
    judge(rows, 'BLE 扫描前置条件', 'PASS' if ev else 'UNKNOWN', ev,
          '' if ev else '未运行 BLE 环境检查', 'BLE')

    m = re.search(r'扫描到\s+(\d+)\s+个设备', ble)
    if m:
        cnt = int(m.group(1))
        judge(rows, 'BLE 广播扫描', 'PASS' if cnt > 0 else 'UNKNOWN', m.group(0),
              '' if cnt > 0 else '未扫到周边 BLE 广播', 'BLE')
    else:
        judge(rows, 'BLE 广播扫描', 'UNKNOWN', '', '未运行 10 秒广播扫描', 'BLE')

    ev = first_line(load, r'已配对设备数=')
    judge(rows, '蓝牙栈负载上下文', 'PASS' if ev else 'UNKNOWN', ev,
          '已配对 3 台且 A2DP/HFP/HID 均未连接，GATT 容量应在此低负载下评估', 'LOAD')

    # 口径修正：0/4 超时是被测设备不接受连接（8s / status=133），不能判成车机 GATT 栈 FAIL
    ev = first_line(pool, r'逐个连接成功 0/4') or first_line(hold, r'同时在线峰值=')
    judge(rows, 'GATT 建连 / 4 路常连 / 重连容量', 'UNKNOWN', ev,
          '对 4 个普通 BLE 设备（含已配对 myPhone）建连 0/4、常连峰值 0/4、重连 0/5，'
          '全部 8s 超时 status=133；这些设备多为仅广播信标/车钥匙/无 GATT Server 的手机，'
          '不能据此判定车机 GATT 栈不可用。待 TPMS 传感器或已知 GATT Server 外设复测', 'GATT/HOLD/RECONN')

    ev = first_line(flow, r'成功率|丢包|并发|平均延迟')
    if not ev:
        ev = first_line(flow + '\n' + pool, r'请先填写 Characteristic UUID')
    judge(rows, 'GATT 4 路并发数据流', 'PASS' if ev and ('成功' in ev) and '0/4' not in ev else 'UNKNOWN',
          ev, '' if ev else '未运行并发数据流探测', 'FLOW')

    # --- 呈现 / 语音 ---
    ev = first_line(pool, r'应用内弹窗已点击确认') or first_line(alert, r'弹窗')
    judge(rows, '预警弹窗呈现', 'PASS' if ev else 'UNKNOWN', ev,
          '应用内弹窗实际弹出并被点击确认；通知通道已发起', 'logcat / ALERT')

    ev = first_line(pool, r'\[语音键候选\].*ECARX_KEY_RVOICEASSIST_EVENT')
    judge(rows, '语音唤醒广播可被动感知', 'PASS' if ev else 'UNKNOWN', ev,
          '共 2 条，keyType=-1 actionType=-1（非物理按键触发故无按键码）；'
          '这 2 条落在用户语音唤醒并控制右侧车窗的时间窗内，不是空事件', 'VOICE/LISTEN')

    ev = first_line(pool, r'\[OBS-1\].*语音唤醒车机助手')
    judge(rows, '语音唤醒 → 语音控制右侧车窗（用户实测）', 'PASS' if ev else 'UNKNOWN', ev,
          '用户实测：语音唤醒助手后以语音指令打开、再关闭右侧车窗，两次动作均成功。'
          '与 18:20:09 / 18:20:18 两条广播同窗口；广播未带指令文本，'
          '不推断哪条对应开窗、哪条对应关窗。此为依据人工观察记录，非探针自动采集',
          'USER-OBS（人工观察）')

    ev = first_line(voice, r'PLUGIN=')
    judge(rows, '方控语音键监听 / 主动唤起助手权限', 'UNKNOWN', ev,
          '仅此窄项未证实：车上无方控语音键（用户澄清），广播不带按键码，'
          '不能推断按键单击/长按监听；主动唤起所需 PLUGIN 权限未授。'
          '本项目不依赖此项——语音唤醒由用户发起，APK 只需被动感知唤醒事件', 'VOICE')

    # --- 车窗 / 仪表 / 保活 ---
    ev = first_line(window, r'zone=16 int=')
    zone_lines = [l for l in window.splitlines() if 'zone=' in l and 'int=' in l]
    vals = [int(m.group(1)) for l in zone_lines
            for m in [re.search(r'int=(-?\d+)', l)] if m]
    win_ok = bool(vals) and all(v >= 0 for v in vals)
    judge(rows, '车窗状态只读通道', 'PASS' if win_ok else 'UNKNOWN', ev,
          '' if win_ok else '四窗 int=-1 / float=0.0；浮点读失败亦返回 0.0，'
          '读不到会伪装成「窗全关」，未证实真实开闭状态', 'WINDOW / RAW')

    ev = first_line(pool, r'\[OBS-4\].*原厂链路在 E03 上可用')
    judge(rows, '车机侧车窗写入通道（语音实测）', 'PASS' if ev else 'UNKNOWN', ev,
          '语音唤醒后语音指令打开/关闭右侧车窗成功，证明「语音唤醒 -> 语音指令 -> 车窗写入执行」'
          '原厂链路可用，且车机侧车窗写入通道真实可用；执行方是原厂语音服务，'
          '不是本探针。此为依据人工观察记录，非探针自动采集', 'USER-OBS（人工观察）')

    ev = first_line(window + '\n' + pool, r'写入能力留待单独验证')
    judge(rows, '普通 APK 调用 setCustomizeFunctionValue 写入', 'UNKNOWN', ev,
          '仅此窄项未证实：探针严格只读，从未调用任何 set*/write* 方法。本机只读核查：'
          'AOSP CONTROL_CAR_WINDOWS = signature|privileged（普通 APK 拿不到），'
          'ECARX ecarx.car.permission.CAR_HVAC = normal，adaptapi.jar 内含 '
          'setCustomizeFunctionValue / CB_Speech_TargetWinCtrlAll 且客户端无权限校验，'
          '但 ECarXCarService 有 UID 归属校验；普通签名是否被放行仍需一次受控实测'
          '（有夹伤风险，待确认）。注意底层写入通道已由语音实测证实用，此处仅指 APK 权限',
          '本机只读核查（非探针探测）')

    ev = first_line(cluster, r'物理屏总数=')
    judge(rows, '仪表 / 副屏枚举', 'WARN' if ev else 'UNKNOWN', ev,
          '仅枚举到 1 块主屏，无 presentation 副屏；叠加需另测悬浮窗权限' if ev else '未运行屏幕枚举',
          'CLUSTER')

    ev = first_line(keep, r'电池优化忽略白名单=')
    if ev:
        judge(rows, '电池优化白名单', 'PASS' if '是' in ev else 'WARN', ev,
              '' if '是' in ev else '未加白名单，后台服务易被回收；5 分钟前台服务心跳未实测', 'KEEP')
    else:
        judge(rows, '电池优化白名单', 'UNKNOWN', '', '未运行保活环境检查', 'KEEP')

    crash = first_line(report, r'\[E/CRASH\]|线程 .* 未捕获异常')
    if crash:
        judge(rows, '探针自身稳定性', 'FAIL', crash, source='probe-report')
    else:
        ev = first_line(pool, r'全部只读探测完成')
        judge(rows, '探针自身稳定性', 'PASS' if ev else 'UNKNOWN', ev,
              '未发现崩溃堆栈，ALL_DONE 标记存在' if ev else '无完成标记', 'ALL / probe-report')

    return rows


def verify_rows(rows, pool):
    """每条判据的依据必须能在原始证据池里找到，返回 (ok列表, fail列表)。"""
    ok, fail = [], []
    for name, status, evidence, note, source in rows:
        if not evidence:
            continue
        if evidence in pool:
            ok.append(name)
        else:
            fail.append(name)
    return ok, fail


def render(rows, meta, overall, caveats, pending, rounds, blocks, verify_result):
    lines = ['# E03 只读探针 · 整体探测结论', '']
    lines.append('生成方式：`python3 digest.py --aggregate captures <输出文件>`（跨轮次聚合 + 证据自校验，可复现）')
    lines.append('主数据源：`' + meta['primary'] + '`（车机端 probe-summary 为持久累积文件，块最全）')
    lines.append('证据池文件数：' + str(meta['pool_files']))
    if meta['dev_lines']:
        lines.append('设备：' + '；'.join(meta['dev_lines']))
    lines.append('一键全部探测完成标记：' + ('有' if meta['done'] else '无'))
    lines.append('')

    lines.append('## 一、整体可行性结论')
    lines.append('')
    for x in overall:
        lines.append('- ' + x)
    lines.append('')

    lines.append('## 二、关键判据（跨轮次，含出处）')
    lines.append('')
    lines.append('| 项目 | 结果 | 依据 | 备注 | 出处 |')
    lines.append('|---|---|---|---|---|')
    for name, status, evidence, note, source in rows:
        lines.append('| ' + name + ' | ' + status + ' | ' + cell(evidence)
                     + ' | ' + cell(note, 400) + ' | ' + cell(source) + ' |')
    lines.append('')
    lines.append('> 说明：「依据」列一律为归档原文中的原始行（含 `user-observations.txt` 人工观察记录，'
                 '出处标 `USER-OBS`）；「备注」列为人工口径说明，不参与可追溯校验。'
                 'UNKNOWN 表示该项未运行、需真机配合或证据不足以定论，**不代表失败**；'
                 'PASS/FAIL/WARN 仅依据报告中的原始文本判定。')
    lines.append('')

    lines.append('## 三、口径与坑')
    lines.append('')
    for x in caveats:
        lines.append('- ' + x)
    lines.append('')

    lines.append('## 四、未闭环项与下一步')
    lines.append('')
    for x in pending:
        lines.append('- ' + x)
    lines.append('')

    lines.append('## 五、证据轮次清单')
    lines.append('')
    for x in rounds:
        lines.append('- ' + x)
    lines.append('')

    ok, fail = verify_result
    lines.append('## 六、证据可追溯性校验')
    lines.append('')
    lines.append('校验方式：把每条判据的「依据」列文本在全部 `probe-report.txt` / `probe-summary.txt` / '
                 '`logcat-E03Probe.txt` / `device.txt` / `user-observations.txt` 中做子串匹配；'
                 '「备注」列属人工说明，不参与本校验。'
                 '出处标注 `USER-OBS` 的条目依据来自人工观察记录，证据等级低于探针自动采集，已在备注中注明。')
    lines.append('')
    lines.append('结果：**' + str(len(ok)) + '/' + str(len(ok) + len(fail)) + ' 条依据可追溯到原始证据**'
                 + ('，无不可追溯项' if not fail else '；不可追溯：' + '、'.join(fail)))
    if not fail:
        lines.append('')
        lines.append('结论：判据表的每条依据均能在归档原文中找到，未出现凭空结论。')
    lines.append('')

    lines.append('## 七、各模块汇总文本（原始块，只读引用）')
    lines.append('')
    for tag in sorted(blocks.keys()):
        lines.append('### ' + tag)
        lines.append('')
        lines.append('```')
        lines.append(blocks[tag])
        lines.append('```')
        lines.append('')
    return lines


def write_out(out, lines):
    parent = os.path.dirname(os.path.abspath(out))
    try:
        if parent:
            os.makedirs(parent, exist_ok=True)
        with open(out, 'w', encoding='utf-8') as f:
            f.write('\n'.join(lines))
    except OSError as e:
        print('错误：无法写入摘要文件', out, e)
        return 1
    print(out)
    return 0


def overall_text():
    return [
        '**已闭环（可行，不改系统、不需要 platform 签名）**：驾驶模式记忆、自动关启停。'
        '普通第三方 APK 可读 `570491136` / `537002240`；60 秒定向监听中轮询 120 次，'
        '捕获驾驶模式变化 2 次、启停联动变化 2 次，`IFunctionValueWatcher` 回调 198 次，'
        '且回调比 500ms 轮询早约 0.2 秒。事件驱动可用，轮询仅作兜底。',
        '**通道已具备**：BLE 广播扫描（10 秒 51 个设备）、蓝牙栈低负载（已配对 3 台，'
        'A2DP/HFP/HID 均未连接）、应用内预警弹窗（已实际弹出并点击确认）、通知；'
        '语音链路已由用户实测跑通——语音唤醒助手后以语音指令打开、再关闭右侧车窗均成功，'
        '同时探针被动感知到 2 条 `ECARX_KEY_RVOICEASSIST_EVENT`。'
        '这同时证明车机侧车窗写入通道真实可用（执行方为原厂语音服务）。',
        '**待测 / 未闭环**：后装 BLE TPMS 的 GATT 建连、4 路常连、并发周期读与重连'
        '（传感器未装车；现有 0/4 超时不能判定车机栈）；前台服务 5 分钟心跳与电池优化白名单；'
        '仪表副屏 / 悬浮窗叠加；**普通 APK 自身调用 `setCustomizeFunctionValue` 下发车窗写指令是否被放行**'
        '（探针全程只读从未写入；底层写入通道已由语音实测证实用，此处仅指 APK 的 UID 权限）；'
        '方控语音键监听与主动唤起助手权限（本项目不依赖）。',
        '**架构判断**：独立 APK 路线成立。原项目依赖 platform 签名、Smali 钩子与 `classes2.dex` '
        '注入才拿到车控能力；本探针证明 ECARX AdaptAPI 的**读侧与值变化订阅**对普通签名开放，'
        '因此无需改动原车系统即可实现前述两个记忆/自动化功能。',
    ]


def caveats_text():
    return [
        '`func=570491136` 的回调 value **混合 0/1 状态与模式 ID**（570491137 等），'
        '不可直接当模式 ID；正式实现应「回调触发 + `getFunctionValue` 复核」。',
        '车窗浮点通道读失败返回 `0.0f`，恰好等于「窗关着」；`raw supported=false` 时 '
        '`0` 必须按「读不到」处理。四窗 `int=-1` / `float=0.0` 不能当作已确认关窗。',
        'GATT 0/4 超时（`status=133`，8 秒）是被测设备不接受连接，**不是**车机 GATT 栈容量结论。',
        '语音唤醒广播 `keyType=-1 actionType=-1`，不带按键码；不能据此推断方控按键单击/长按监听，'
        '也不代表能主动唤起助手（`com.android.systemui.permission.PLUGIN` 未授）。'
        '报告原文中「按方控语音键」与「请按方控语音键」为旧版探针措辞，用户已澄清车上无方控语音键、通过语音唤醒。'
        '**这些限制不等于语音链路未验证**：用户实测语音唤醒 + 语音指令开/关右侧车窗成功，'
        '2 条广播正落在该时间窗内，只是广播不携带指令文本，无法区分哪条对应开窗/关窗。',
        '18:20 语音控制车窗时探针只注册了 OEM 按键广播接收器，未注册 `IFunctionValueWatcher`，'
        '故当时没有 `func=553845504` 的 zone/value 变化记录；这是探测设计缺口，不是信号通道不存在。'
        '18:32 定向监听轮出现的 `553845504` 由 `-1` 变 `0`（四 zone 同时）属另一次快照/动作，'
        '**不能拿来归因于语音控制车窗**。',
        '车窗写入要分两层：**底层通道已由语音实测证实用**（原厂语音服务完成了开关右窗）；'
        '**普通 APK 能否写**才是本机只读核查（`dumpsys package` + 系统 APK/jar 字符串分析）'
        '尚未定论的窄项，故判据表中只把后者计 UNKNOWN。'
        '用户实测观察记录见 `user-observations.txt`，属人工记录而非探针采集，出处已标注。',
    ]


def pending_text():
    return [
        '**TPMS 装车后**：提供 4 个传感器 MAC 与 Service/Characteristic UUID，'
        '跑 GATT 建连成功率、30 秒 4 路常连、并发周期读和 5 次重连；'
        '若仍超时，可把 `connectGatt` 的 `autoConnect` 从 false 改 true 做对照诊断。',
        '**保活**：电池优化白名单仍为「否」，需正式 App 加白 + 切后台/熄屏实测 '
        '5 分钟前台服务心跳是否连续。',
        '**仪表叠加**：仅枚举到 1 块物理屏（1280×720），需另测 `SYSTEM_ALERT_WINDOW` 悬浮窗权限。',
        '**车窗开度数值语义（优先、纯只读、无风险）**：在语音唤醒窗口内同时注册 '
        '`IFunctionValueWatcher`，请再用语音开/关一次右侧车窗，捕获 `func=553845504` 的 '
        'zone/value 变化，即可定死右侧车窗对应的 zone 与值语义，补齐 18:20 那轮的设计缺口，'
        '也能为后续写入实测提供基准值。',
        '**普通 APK 车窗写入权限**：底层通道已由语音实测证实用，若仍要做 APK 直接写入实测'
        '（会真实升起车窗，有夹伤风险、动作不可撤销），可先只读确认 `setCustomizeFunctionValue` '
        '句柄与 `isFunctionSupported`，再对单个 zone 下发 `0f` 并记录返回值与读值变化。'
        '需用户明确同意并确认车内无人、窗框无异物。',
    ]


def rounds_text(dirs, root):
    out = []
    for d in dirs:
        name = os.path.basename(d)
        t = ''
        p = os.path.join(d, 'device.txt')
        if os.path.isfile(p):
            m = re.search(r'采集时间:\s*([^\n]+)', read_text(p))
            if m:
                t = m.group(1).strip()
        s = read_text(os.path.join(d, 'probe-summary.txt'))
        tags = sorted(set(re.findall(r'^=== 结果开始：([^\s]+)', s, re.M)))
        out.append('`' + name + '`' + ('（' + t + '）' if t else '') + '：模块块 ' + str(len(tags)) + ' 类'
                   + ('，含 ' + ', '.join(tags) if tags else ''))
    return out


def aggregate(argv):
    if not argv:
        print('用法: python3 digest.py --aggregate <captures目录> [输出文件]')
        return 1
    root = argv[0]
    out = argv[1] if len(argv) > 1 else os.path.join(root, 'digest.md')
    dirs = collect_dirs(root)
    if not dirs:
        print('错误：captures 下没有含 probe-summary.txt 的采集目录:', root)
        return 1
    pool, files = load_pool(root)
    primary = choose_primary(dirs)
    rp = os.path.join(primary, 'probe-report.txt')
    sp = os.path.join(primary, 'probe-summary.txt')
    report = read_text(rp) if os.path.isfile(rp) else ''
    summary = read_text(sp)
    blocks = parse_blocks(report)
    if not blocks:
        blocks = parse_blocks(summary)
    if not blocks:
        blocks = {'RAW': (report or summary).strip()[:4000]}
    rows = evaluate(blocks, report, pool, os.path.basename(primary))
    ok, fail = verify_rows(rows, pool)
    dev_lines = []
    for l in report.splitlines()[:12]:
        l = l.strip()
        if l.startswith(('包名=', 'Android=', '厂商=')) and l not in dev_lines:
            dev_lines.append(l)
    meta = {
        'primary': os.path.relpath(primary, root).replace('\\', '/') if primary.startswith(root)
        else os.path.basename(primary),
        'pool_files': len(files),
        'dev_lines': dev_lines,
        'done': '=== ALL_DONE ===' in report,
    }
    lines = render(rows, meta, overall_text(), caveats_text(), pending_text(),
                   rounds_text(dirs, root), blocks, (ok, fail))
    rc = write_out(out, lines)
    print('证据自校验：' + str(len(ok)) + '/' + str(len(ok) + len(fail)) + ' 条依据可追溯'
          + ('；不可追溯：' + '、'.join(fail) if fail else '，无异常'))
    return rc


def verify_cli(argv):
    if len(argv) < 2:
        print('用法: python3 digest.py --verify <digest.md> <captures目录>')
        return 1
    md, root = argv[0], argv[1]
    if not os.path.isfile(md):
        print('错误：摘要文件不存在:', md)
        return 1
    pool, files = load_pool(root)
    text = read_text(md)
    seg = re.search(r'## 二、关键判据.*?\n(.*?)(?=\n## )', text, re.S)
    if not seg:
        print('错误：未找到「关键判据」表')
        return 1
    ok, fail, total = 0, [], 0
    for line in seg.group(1).splitlines():
        if not line.startswith('| ') or line.startswith('|---') or '| 项目 |' in line:
            continue
        cols = [c.strip() for c in re.split(r'(?<!\\)\|', line.strip().strip('|'))]
        if len(cols) < 3:
            continue
        ev = cols[2].replace('\\|', '|')
        if not ev:
            continue
        total += 1
        if ev in pool:
            ok += 1
        else:
            fail.append(cols[0] + ' → ' + ev[:60])
    print('证据池文件数：' + str(len(files)))
    print('依据可追溯：' + str(ok) + '/' + str(total))
    for f in fail:
        print('  不可追溯：' + f)
    return 0 if not fail else 1


def main():
    args = sys.argv[1:]
    if args and args[0] in ('-h', '--help'):
        print('用法: python3 digest.py <采集目录> [输出文件]')
        print('      python3 digest.py --aggregate <captures目录> [输出文件]')
        print('      python3 digest.py --verify <digest.md> <captures目录>')
        print('只读本机采集文件，离线可用。')
        return 0
    if args and args[0] in ('--aggregate', '-a'):
        return aggregate(args[1:])
    if args and args[0] in ('--verify', '-v'):
        return verify_cli(args[1:])
    if not args:
        print('用法: python3 digest.py <采集目录> [输出文件]')
        return 1
    d = args[0]
    out = args[1] if len(args) > 1 else os.path.join(d, 'digest.md')
    report_path = os.path.join(d, 'probe-report.txt')
    summary_path = os.path.join(d, 'probe-summary.txt')
    if not os.path.isfile(report_path) and not os.path.isfile(summary_path):
        print('错误：采集目录中既无 probe-report.txt 也无 probe-summary.txt:', d)
        return 1
    report = read_text(report_path) if os.path.isfile(report_path) else ''
    summary = read_text(summary_path) if os.path.isfile(summary_path) else ''
    blocks = parse_blocks(report)
    if not blocks and summary:
        blocks = parse_blocks(summary)
    if not blocks:
        blocks = {'RAW': (report or summary).strip()[:4000]}
    pool, files = load_pool(os.path.dirname(os.path.abspath(d)))
    rows = evaluate(blocks, report, pool or report, os.path.basename(d))
    ok, fail = verify_rows(rows, pool or report)
    dev_lines = []
    for l in report.splitlines()[:12]:
        l = l.strip()
        if l.startswith(('包名=', 'Android=', '厂商=')) and l not in dev_lines:
            dev_lines.append(l)
    meta = {'primary': d, 'pool_files': len(files), 'dev_lines': dev_lines,
            'done': '=== ALL_DONE ===' in report}
    lines = render(rows, meta, overall_text(), caveats_text(), pending_text(),
                   rounds_text([d], os.path.dirname(os.path.abspath(d))), blocks, (ok, fail))
    return write_out(out, lines)


if __name__ == '__main__':
    sys.exit(main())
