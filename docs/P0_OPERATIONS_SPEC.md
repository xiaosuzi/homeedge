# HomeEdge Remote P0 操作功能详细规格书

> 版本: v1.0
> 日期: 2026-04-13
> 优先级: P0 (商业化必需)

---

## 目录

1. [功能规格总览](#1-功能规格总览)
2. [长按 (Long Press)](#2-长按-long-press)
3. [双击 (Double Tap)](#3-双击-double-tap)
4. [缩放 (Pinch Zoom)](#4-缩放-pinch-zoom)
5. [完整拖拽 (Drag)](#5-完整拖拽-drag)
6. [按键事件 (Key Press)](#6-按键事件-key-press)
7. [系统按键 (System Keys)](#7-系统按键-system-keys)
8. [文本输入同步 (Text Input)](#8-文本输入同步-text-input)
9. [剪贴板同步 (Clipboard)](#9-剪贴板同步-clipboard)

---

## 1. 功能规格总览

### 1.1 P0 操作功能清单

| # | 功能 | Agent | Web | Backend | 预估工时 |
|---|------|:-----:|:---:|:-------:|----------|
| 1 | 长按 (Long Press) | ✅ | ✅ | - | 2天 |
| 2 | 双击 (Double Tap) | ✅ | ✅ | - | 1天 |
| 3 | 缩放 (Pinch Zoom) | ✅ | ✅ | - | 3天 |
| 4 | 完整拖拽 (Drag) | ✅ | ✅ | - | 2天 |
| 5 | 按键事件 (Key Press) | ✅ | ✅ | - | 2天 |
| 6 | 系统按键 (返回/Home) | ✅ | ✅ | - | 2天 |
| 7 | 文本输入同步 | ✅ | ✅ | - | 3天 |
| 8 | 剪贴板同步 (双向) | ✅ | ✅ | ✅ | 3天 |
| **总计** | - | - | - | - | **18天** |

### 1.2 消息协议

所有控制消息通过 WebSocket DataChannel 传输，格式统一为 JSON：

```json
{
  "action": "<action_type>",
  "params": {},
  "timestamp": 1713000000000,
  "deviceId": "device_001"
}
```

---

## 2. 长按 (Long Press)

### 2.1 功能描述

用户在远程屏幕上长按某个位置超过 500ms，触发长按事件。

### 2.2 技术实现

#### Agent 端 (TouchService.java)

```java
// 新增方法
private void performLongPress(int x, int y) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        GestureDescription.Builder builder = new GestureDescription.Builder();
        Path path = new Path();
        path.moveTo(x, y);

        // 长按: 500ms 按住不动
        GestureDescription gesture = builder
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 500))
                .build();

        dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                Log.d(TAG, "Long press completed at (" + x + ", " + y + ")");
            }
        }, null);
    }
}
```

#### AgentService.java 修改

```java
// handleControlMessage 中添加
case "longpress":
    int lpx = (int) (json.getDouble("x") * screenWidth);
    int lpy = (int) (json.getDouble("y") * screenHeight);
    Intent longPressIntent = new Intent(this, TouchService.class);
    longPressIntent.setAction("longpress");
    longPressIntent.putExtra("x", lpx);
    longPressIntent.putExtra("y", lpy);
    startService(longPressIntent);
    break;
```

#### Web 端 (index.html)

```javascript
// 长按检测
let longPressTimer = null;
const LONG_PRESS_DELAY = 500;

canvas.addEventListener('mousedown', (e) => {
    longPressTimer = setTimeout(() => {
        sendControlMessage('longpress', {
            x: e.clientX / canvas.width,
            y: e.clientY / canvas.height
        });
    }, LONG_PRESS_DELAY);
});

canvas.addEventListener('mouseup', () => {
    if (longPressTimer) {
        clearTimeout(longPressTimer);
        longPressTimer = null;
    }
});

function sendControlMessage(action, params) {
    if (!isConnected || !dataChannel) return;
    dataChannel.send(JSON.stringify({
        action: action,
        params: params,
        timestamp: Date.now(),
        deviceId: currentDeviceId
    }));
}
```

### 2.3 UI设计

| 状态 | 视觉反馈 |
|------|----------|
| 按下开始 | 显示圆形指示器 |
| 长按进行中 (0-500ms) | 圆形逐渐放大 + 震动反馈 |
| 长按完成 | 触发系统长按效果 |

---

## 3. 双击 (Double Tap)

### 3.1 功能描述

用户在远程屏幕上快速连续点击两次，触发双击事件 (间隔 < 300ms)。

### 3.2 技术实现

#### Agent 端

```java
private void performDoubleTap(int x, int y) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        GestureDescription.Builder builder = new GestureDescription.Builder();
        Path path = new Path();

        // 第一次点击
        path.moveTo(x, y);
        // 抬起
        path.moveTo(x, y);

        GestureDescription click1 = builder
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 50))
                .build();

        // 第二次点击 (100ms后)
        builder = new GestureDescription.Builder();
        path = new Path();
        path.moveTo(x, y);

        GestureDescription click2 = builder
                .addStroke(new GestureDescription.StrokeDescription(path, 150, 200))
                .build();

        dispatchGesture(click1, null, null);
        new Handler().postDelayed(() -> {
            dispatchGesture(click2, null, null);
        }, 100);
    }
}
```

#### Web 端

```javascript
let lastClickTime = 0;
const DOUBLE_TAP_DELAY = 300;

canvas.addEventListener('click', (e) => {
    const now = Date.now();
    if (now - lastClickTime < DOUBLE_TAP_DELAY) {
        // 双击
        sendControlMessage('doubletap', {
            x: e.clientX / canvas.width,
            y: e.clientY / canvas.height
        });
        lastClickTime = 0;
    } else {
        lastClickTime = now;
        // 单击延迟处理
        setTimeout(() => {
            if (lastClickTime !== 0) {
                // 触发单击
                sendControlMessage('tap', {
                    x: e.clientX / canvas.width,
                    y: e.clientY / canvas.height
                });
                lastClickTime = 0;
            }
        }, DOUBLE_TAP_DELAY);
    }
});
```

### 3.3 规格参数

| 参数 | 值 |
|------|-----|
| 双击间隔 | < 300ms |
| 位置容差 | < 20px |

---

## 4. 缩放 (Pinch Zoom)

### 4.1 功能描述

用户在远程屏幕上使用双指进行缩放操作 (放大/缩小)。

### 4.2 技术实现

#### Agent 端

```java
private void performPinchZoom(int centerX, int centerY, float scale) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        // scale > 1.0 表示放大, scale < 1.0 表示缩小
        int delta = (int) ((scale - 1.0f) * 500);

        // 获取屏幕尺寸
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        Display display = wm.getDefaultDisplay();
        Point size = new Point();
        display.getRealSize(size);

        // 计算缩放后的矩形区域
        int newWidth = (int) (size.x * scale);
        int newHeight = (int) (size.y * scale);
        int left = centerX - newWidth / 2;
        int top = centerY - newHeight / 2;

        // 使用 ScaleGestureDetector 更精确
        Log.d(TAG, String.format("Pinch zoom: center=(%d,%d), scale=%.2f", centerX, centerY, scale));
    }
}
```

#### Web 端

```javascript
let initialPinchDistance = 0;
let initialScale = 1.0;

canvas.addEventListener('touchstart', (e) => {
    if (e.touches.length === 2) {
        const dx = e.touches[0].clientX - e.touches[1].clientX;
        const dy = e.touches[0].clientY - e.touches[1].clientY;
        initialPinchDistance = Math.sqrt(dx * dx + dy * dy);
        e.preventDefault();
    }
}, { passive: false });

canvas.addEventListener('touchmove', (e) => {
    if (e.touches.length === 2) {
        const dx = e.touches[0].clientX - e.touches[1].clientX;
        const dy = e.touches[0].clientY - e.touches[1].clientY;
        const currentDistance = Math.sqrt(dx * dx + dy * dy);

        if (initialPinchDistance > 0) {
            const scale = currentDistance / initialPinchDistance;

            // 计算中心点
            const centerX = (e.touches[0].clientX + e.touches[1].clientX) / 2;
            const centerY = (e.touches[0].clientY + e.touches[1].clientY) / 2;

            sendControlMessage('pinchzoom', {
                centerX: centerX / canvas.width,
                centerY: centerY / canvas.height,
                scale: scale,
                delta: scale - 1.0
            });

            initialPinchDistance = currentDistance;
        }
        e.preventDefault();
    }
}, { passive: false });
```

### 4.3 规格参数

| 参数 | 值 |
|------|-----|
| 缩放范围 | 0.5x - 3.0x |
| 最小距离 | 50px |
| 更新频率 | 60fps |

---

## 5. 完整拖拽 (Drag)

### 5.1 功能描述

用户在远程屏幕上按住并拖动元素，触发拖拽操作。

### 5.2 技术实现

#### Agent 端

```java
private void performDrag(int startX, int startY, int endX, int endY) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        GestureDescription.Builder builder = new GestureDescription.Builder();
        Path path = new Path();

        // 移动路径
        path.moveTo(startX, startY);
        path.lineTo(endX, endY);

        // 持续时间: 根据距离计算 (100-500ms)
        long duration = Math.min(500, Math.max(100, calculateDistance(startX, startY, endX, endY) / 2));

        GestureDescription gesture = builder
                .addStroke(new GestureDescription.StrokeDescription(path, 0, duration))
                .build();

        dispatchGesture(gesture, null, null);
    }
}

private long calculateDistance(int x1, int y1, int x2, int y2) {
    int dx = x2 - x1;
    int dy = y2 - y1;
    return (long) Math.sqrt(dx * dx + dy * dy);
}
```

#### Web 端

```javascript
let isDragging = false;
let dragStartX = 0;
let dragStartY = 0;

canvas.addEventListener('mousedown', (e) => {
    isDragging = true;
    dragStartX = e.clientX;
    dragStartY = e.clientY;
});

canvas.addEventListener('mousemove', (e) => {
    if (!isDragging) return;

    const currentX = e.clientX;
    const currentY = e.clientY;

    // 检测是否移动超过阈值
    const distance = Math.sqrt(
        Math.pow(currentX - dragStartX, 2) +
        Math.pow(currentY - dragStartY, 2)
    );

    if (distance > 10) { // 超过10px认为是拖拽
        sendControlMessage('drag', {
            startX: dragStartX / canvas.width,
            startY: dragStartY / canvas.height,
            endX: currentX / canvas.width,
            endY: currentY / canvas.height,
            deltaX: (currentX - dragStartX) / canvas.width,
            deltaY: (currentY - dragStartY) / canvas.height
        });
    }
});

canvas.addEventListener('mouseup', (e) => {
    if (isDragging) {
        // 结束拖拽
        isDragging = false;
    }
});
```

---

## 6. 按键事件 (Key Press)

### 6.1 功能描述

用户通过虚拟键盘或物理键盘发送按键事件到远程设备。

### 6.2 技术实现

#### Agent 端 (KeyService.java)

```java
public class KeyService extends AccessibilityService {

    public void sendKeyEvent(int keyCode) {
        // 使用AccessibilityService发送按键
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // Android 7.0+ 可以使用 dispatchGesture 模拟按键
        }
    }

    public void sendTextInput(String text) {
        // 使用剪贴板+粘贴方式输入文本
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText("input", text);
        clipboard.setPrimaryClip(clip);

        // 模拟粘贴操作
        performGlobalAction(GLOBAL_ACTION_PASTE);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}
}
```

#### AgentService.java 修改

```java
case "keypress":
    int keyCode = json.getInt("keyCode");
    Intent keyIntent = new Intent(this, KeyService.class);
    keyIntent.setAction("keypress");
    keyIntent.putExtra("keyCode", keyCode);
    startService(keyIntent);
    break;

case "textinput":
    String text = json.getString("text");
    Intent textIntent = new Intent(this, KeyService.class);
    textIntent.setAction("textinput");
    textIntent.putExtra("text", text);
    startService(textIntent);
    break;
```

#### Web 端

```javascript
// 虚拟键盘 UI
const virtualKeyboard = `
    <div id="virtual-keyboard">
        <button data-key="KEYCODE_BACK">返回</button>
        <button data-key="KEYCODE_HOME">主页</button>
        <button data-key="KEYCODE_APP_SWITCH">任务</button>
        <button data-key="KEYCODE_VOLUME_UP">音量+</button>
        <button data-key="KEYCODE_VOLUME_DOWN">音量-</button>
        <input type="text" id="text-input" placeholder="输入文本...">
    </div>
`;

// 虚拟按键发送
document.querySelectorAll('[data-key]').forEach(btn => {
    btn.addEventListener('click', () => {
        const keyCode = btn.dataset.key;
        sendControlMessage('keypress', { keyCode });
    });
});

// 文本输入
document.getElementById('text-input').addEventListener('keypress', (e) => {
    if (e.key === 'Enter') {
        sendControlMessage('textinput', { text: e.target.value });
        e.target.value = '';
    }
});

// 物理键盘监听
document.addEventListener('keydown', (e) => {
    if (e.target.tagName === 'INPUT') return;

    const keyMap = {
        'Escape': 'KEYCODE_BACK',
        'Enter': 'KEYCODE_ENTER',
        'ArrowLeft': 'KEYCODE_DPAD_LEFT',
        'ArrowRight': 'KEYCODE_DPAD_RIGHT',
        'ArrowUp': 'KEYCODE_DPAD_UP',
        'ArrowDown': 'KEYCODE_DPAD_DOWN'
    };

    if (keyMap[e.key]) {
        sendControlMessage('keypress', { keyCode: keyMap[e.key] });
    }
});
```

### 6.3 支持按键

| 按键名称 | Android KeyCode | 描述 |
|----------|-----------------|------|
| 返回 | KEYCODE_BACK | 返回键 |
| 主页 | KEYCODE_HOME | Home键 |
| 任务 | KEYCODE_APP_SWITCH | 多任务键 |
| 音量+ | KEYCODE_VOLUME_UP | 音量增加 |
| 音量- | KEYCODE_VOLUME_DOWN | 音量减少 |
| 电源 | KEYCODE_POWER | 电源键 |
| 向上 | KEYCODE_DPAD_UP | 方向键上 |
| 向下 | KEYCODE_DPAD_DOWN | 方向键下 |

---

## 7. 系统按键 (System Keys)

### 7.1 功能描述

提供系统级按键的快捷操作按钮。

### 7.2 技术实现

#### Agent 端

```java
public boolean performSystemAction(int action) {
    switch (action) {
        case ACTION_BACK:
            return performGlobalAction(GLOBAL_ACTION_BACK);
        case ACTION_HOME:
            return performGlobalAction(GLOBAL_ACTION_HOME);
        case ACTION_RECENTS:
            return performGlobalAction(GLOBAL_ACTION_RECENTS);
        case ACTION_LOCK:
            return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        case ACTION_POWER:
            // 电源键需要特殊处理
            return sendPowerKey(true);
        default:
            return false;
    }
}

private boolean sendPowerKey(boolean pressed) {
    // 使用Runtime执行input keyevent命令
    try {
        String cmd = pressed ? "input keyevent --longpress 26" : "input keyevent 26";
        Runtime.getRuntime().exec(cmd);
        return true;
    } catch (Exception e) {
        Log.e(TAG, "Failed to send power key", e);
        return false;
    }
}
```

#### Web 端 (快捷工具栏)

```html
<div id="control-toolbar">
    <button id="btn-back" title="返回">
        <svg>...</svg>
    </button>
    <button id="btn-home" title="主页">
        <svg>...</svg>
    </button>
    <button id="btn-recents" title="任务">
        <svg>...</svg>
    </button>
    <button id="btn-power" title="电源">
        <svg>...</svg>
    </button>
    <button id="btn-volume" title="音量">
        <svg>...</svg>
    </button>
</div>

<script>
const systemActions = {
    'btn-back': 'back',
    'btn-home': 'home',
    'btn-recents': 'recents',
    'btn-power': 'power',
    'btn-volume': 'volume'
};

Object.entries(systemActions).forEach(([id, action]) => {
    document.getElementById(id).addEventListener('click', () => {
        sendControlMessage('systemaction', { action });
    });
});
</script>
```

---

## 8. 文本输入同步 (Text Input)

### 8.1 功能描述

将本地键盘输入同步到远程设备的文本输入框。

### 8.2 技术实现

#### Agent 端

```java
public void handleTextInput(String text) {
    if (text == null || text.isEmpty()) return;

    ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
    ClipData clip = ClipData.newPlainText("remote_input", text);
    clipboard.setPrimaryClip(clip);

    // 延迟等待输入框获得焦点
    new Handler(Looper.getMainLooper()).postDelayed(() -> {
        // 模拟粘贴
        performGlobalAction(GLOBAL_ACTION_PASTE);
    }, 100);
}

public void handleKeyInput(int keyCode) {
    // 处理特殊按键
    try {
        String cmd = String.format("input keyevent %d", keyCode);
        Runtime.getRuntime().exec(cmd);
    } catch (Exception e) {
        Log.e(TAG, "Failed to send key event", e);
    }
}
```

#### Web 端

```javascript
// 文本输入处理
let textInputBuffer = '';
let inputTimeout = null;

function handleTextInput(text) {
    if (!text) return;

    // 对于短文本，直接发送
    if (text.length < 50) {
        sendControlMessage('textinput', { text: text });
    } else {
        // 对于长文本，分段发送
        const chunks = text.match(/.{1,50}/g) || [];
        chunks.forEach((chunk, i) => {
            setTimeout(() => {
                sendControlMessage('textinput', { text: chunk });
            }, i * 100);
        });
    }
}

// 输入框获取焦点时启用远程输入模式
const remoteInput = document.createElement('input');
remoteInput.type = 'text';
remoteInput.id = 'remote-text-input';
remoteInput.style.cssText = 'position:absolute;opacity:0;pointer-events:none;';

canvas.parentElement.appendChild(remoteInput);

remoteInput.addEventListener('input', (e) => {
    handleTextInput(e.target.value);
    e.target.value = ''; // 清空准备下次输入
});

// 切换到远程输入模式
function enableRemoteInputMode() {
    remoteInput.style.pointerEvents = 'auto';
    remoteInput.focus();
}

function disableRemoteInputMode() {
    remoteInput.blur();
    remoteInput.style.pointerEvents = 'none';
}
```

### 8.3 文本输入UI设计

```
┌─────────────────────────────────────────┐
│  远程设备                              │
│  ┌─────────────────────────────────┐   │
│  │ 点击此处输入文本...              │   │  ← 用户点击激活输入
│  └─────────────────────────────────┘   │
│                                         │
│  ┌─────────────────────────────────┐   │
│  │ 🔤 [远程键盘面板]               │   │  ← 激活后显示远程键盘
│  │ [ABC] [DEF] [GHI] ...          │   │
│  └─────────────────────────────────┘   │
└─────────────────────────────────────────┘
```

---

## 9. 剪贴板同步 (Clipboard)

### 9.1 功能描述

实现控制端与被控端之间的双向剪贴板同步。

### 9.2 技术实现

#### Backend 端 (server.js)

```javascript
// 新增剪贴板消息处理
const clipboardSync = {
    pending: new Map(), // deviceId -> clipboardData
    cache: new Map()     // deviceId -> lastClipboard
};

function handleClipboardMessage(ws, data) {
    const { action, content, deviceId, targetDeviceId } = data;

    switch (action) {
        case 'push_to_device':
            // 从Web推送到Agent
            broadcastToDevice(targetDeviceId, {
                type: 'clipboard',
                action: 'set',
                content: content
            });
            break;

        case 'pull_from_device':
            // 从Agent拉取
            requestDeviceClipboard(targetDeviceId).then(clipboard => {
                ws.send(JSON.stringify({
                    type: 'clipboard',
                    action: 'pull_result',
                    content: clipboard,
                    deviceId: targetDeviceId
                }));
            });
            break;

        case 'push_to_web':
            // 从Agent推送到Web
            ws.send(JSON.stringify({
                type: 'clipboard',
                action: 'set',
                content: content,
                deviceId: deviceId
            }));
            break;
    }
}
```

#### Agent 端 (ClipboardService.java)

```java
public class ClipboardService {
    private ClipboardManager clipboardManager;
    private ClipboardListener listener;

    public interface ClipboardListener {
        void onClipboardChanged(String text);
    }

    public void setClipboardListener(ClipboardListener listener) {
        this.listener = listener;
    }

    public void setClipboard(String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText("homeedge", text);
        clipboard.setPrimaryClip(clip);
    }

    public String getClipboard() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard.hasPrimaryClip()) {
            return clipboard.getPrimaryClip().getItemAt(0).getText().toString();
        }
        return "";
    }

    // 监听剪贴板变化
    public void startListening() {
        clipboardManager.addPrimaryClipChangedListener(() -> {
            String text = getClipboard();
            if (listener != null && text != null && !text.isEmpty()) {
                listener.onClipboardChanged(text);
            }
        });
    }
}
```

#### AgentService.java 修改

```java
case "clipboard_set":
    String text = json.getString("text");
    clipboardService.setClipboard(text);
    break;

case "clipboard_get":
    String clipboardText = clipboardService.getClipboard();
    sendToWeb(JSON.stringify({
        type: "clipboard",
        action: "pull_result",
        content: clipboardText
    }));
    break;
```

#### Web 端

```javascript
// 剪贴板同步UI
const clipboardSyncToggle = `
    <div id="clipboard-sync">
        <label>
            <input type="checkbox" id="clipboard-auto-sync">
            自动同步剪贴板
        </label>
        <button id="clipboard-push">推送到设备</button>
        <button id="clipboard-pull">从设备拉取</button>
    </div>
`;

// 剪贴板变化监听
document.addEventListener('copy', async (e) => {
    if (document.getElementById('clipboard-auto-sync').checked) {
        const text = e.clipboardData.getData('text');
        if (text) {
            sendControlMessage('clipboard_set', { text });
        }
    }
});

document.addEventListener('paste', async (e) => {
    if (document.getElementById('clipboard-auto-sync').checked) {
        const text = await navigator.clipboard.readText();
        if (text) {
            sendControlMessage('clipboard_set', { text });
        }
    }
});

// 手动同步按钮
document.getElementById('clipboard-push').addEventListener('click', async () => {
    const text = await navigator.clipboard.readText();
    if (text) {
        sendControlMessage('clipboard_set', { text });
        showToast('已推送到设备');
    }
});

document.getElementById('clipboard-pull').addEventListener('click', () => {
    sendControlMessage('clipboard_get', {});
});

// 接收设备剪贴板
function handleClipboardMessage(data) {
    if (data.action === 'pull_result') {
        navigator.clipboard.writeText(data.content);
        showToast('已从设备拉取到剪贴板');
    }
}
```

### 9.3 剪贴板同步UI

```
┌─────────────────────────────────────────┐
│  剪贴板同步                            │
│  ☑ 自动同步                            │
│  [推送到设备]  [从设备拉取]             │
│                                         │
│  状态: 已同步 ✓                        │
└─────────────────────────────────────────┘
```

---

## 10. 文件传输 (补充)

### 10.1 功能描述

支持文件从控制端传输到被控端设备。

### 10.2 技术实现

#### Web 端

```javascript
// 文件上传UI
const fileUploadUI = `
    <div id="file-upload">
        <input type="file" id="file-input" multiple>
        <div id="upload-progress"></div>
        <div id="upload-list"></div>
    </div>
`;

// 文件上传处理
document.getElementById('file-input').addEventListener('change', async (e) => {
    const files = e.target.files;
    for (const file of files) {
        await uploadFile(file);
    }
});

async function uploadFile(file) {
    const chunkSize = 64 * 1024; // 64KB
    const totalChunks = Math.ceil(file.size / chunkSize);

    for (let i = 0; i < totalChunks; i++) {
        const chunk = file.slice(i * chunkSize, (i + 1) * chunkSize);
        const buffer = await chunk.arrayBuffer();

        sendControlMessage('file_chunk', {
            filename: file.name,
            chunkIndex: i,
            totalChunks: totalChunks,
            data: arrayBufferToBase64(buffer)
        });

        updateProgress(i / totalChunks * 100);
    }

    // 完成传输
    sendControlMessage('file_complete', {
        filename: file.name,
        size: file.size
    });
}
```

#### Agent 端

```java
// 文件接收处理
case "file_chunk":
    String filename = json.getString("filename");
    int chunkIndex = json.getInt("chunkIndex");
    int totalChunks = json.getInt("totalChunks");
    String chunkData = json.getString("data");

    saveFileChunk(filename, chunkIndex, totalChunks, chunkData);
    break;

case "file_complete":
    String fname = json.getString("filename");
    long fsize = json.getLong("size");
    installFile(fname, fsize);
    break;
```

---

## 11. 开发任务清单

### 11.1 Agent 端任务

| # | 文件 | 任务 | 状态 |
|---|------|------|:----:|
| 1 | TouchService.java | 添加 performLongPress() | ⬜ |
| 2 | TouchService.java | 添加 performDoubleTap() | ⬜ |
| 3 | TouchService.java | 添加 performPinchZoom() | ⬜ |
| 4 | TouchService.java | 完善 performDrag() | ⬜ |
| 5 | KeyService.java | 新建文件处理按键 | ⬜ |
| 6 | AgentService.java | 添加 case "longpress" | ⬜ |
| 7 | AgentService.java | 添加 case "doubletap" | ⬜ |
| 8 | AgentService.java | 添加 case "pinchzoom" | ⬜ |
| 9 | AgentService.java | 添加 case "keypress" | ⬜ |
| 10 | AgentService.java | 添加 case "textinput" | ⬜ |
| 11 | AgentService.java | 添加 case "clipboard_set/get" | ⬜ |
| 12 | AgentService.java | 添加 case "file_chunk/complete" | ⬜ |
| 13 | ClipboardService.java | 新建剪贴板服务 | ⬜ |

### 11.2 Web 端任务

| # | 文件 | 任务 | 状态 |
|---|------|------|:----:|
| 1 | index.html | 添加长按检测逻辑 | ⬜ |
| 2 | index.html | 添加双击检测逻辑 | ⬜ |
| 3 | index.html | 添加缩放检测逻辑 | ⬜ |
| 4 | index.html | 完善拖拽逻辑 | ⬜ |
| 5 | index.html | 添加虚拟键盘UI | ⬜ |
| 6 | index.html | 添加系统按键工具栏 | ⬜ |
| 7 | index.html | 添加文本输入框 | ⬜ |
| 8 | index.html | 添加剪贴板同步UI | ⬜ |
| 9 | index.html | 添加文件上传UI | ⬜ |
| 10 | styles.css | 添加控件样式 | ⬜ |

### 11.3 Backend 端任务

| # | 文件 | 任务 | 状态 |
|---|------|------|:----:|
| 1 | server.js | 添加剪贴板消息路由 | ⬜ |
| 2 | server.js | 添加文件分片传输 | ⬜ |
| 3 | server.js | 添加剪贴板缓存 | ⬜ |

---

## 12. 测试用例

### 12.1 长按测试

| 用例 | 输入 | 预期结果 |
|------|------|----------|
| UC1 | 按住500ms | 触发长按 |
| UC2 | 按住300ms松开 | 触发单击 |
| UC3 | 长按后移动 | 触发拖拽 |

### 12.2 双击测试

| 用例 | 输入 | 预期结果 |
|------|------|----------|
| UC1 | 快速点击2次 (<300ms) | 触发双击 |
| UC2 | 点击2次 (>300ms) | 触发两次单击 |
| UC3 | 三次快速点击 | 触发双击+单击 |

### 12.3 缩放测试

| 用例 | 输入 | 预期结果 |
|------|------|----------|
| UC1 | 双指张开 | 放大 |
| UC2 | 双指合拢 | 缩小 |
| UC3 | 单指操作 | 无效果 |

### 12.4 文本输入测试

| 用例 | 输入 | 预期结果 |
|------|------|----------|
| UC1 | 英文短文本 | 正确输入 |
| UC2 | 中文文本 | 正确输入 |
| UC3 | 特殊字符 | 正确输入 |
| UC4 | 长文本 (>100字符) | 分段正确输入 |

---

## 13. 验收标准

### 13.1 功能验收

- [ ] 长按能触发系统长按菜单
- [ ] 双击能触发应用内双击事件
- [ ] 缩放能正确放大/缩小屏幕
- [ ] 拖拽能移动元素
- [ ] 虚拟按键能发送对应按键
- [ ] 文本输入能正确输入到焦点控件
- [ ] 剪贴板能双向同步

### 13.2 性能验收

| 指标 | 目标值 |
|------|--------|
| 按键延迟 | < 100ms |
| 文本输入延迟 | < 200ms |
| 缩放响应 | < 50ms |
| 拖拽流畅度 | 60fps |

---

**文档结束**
