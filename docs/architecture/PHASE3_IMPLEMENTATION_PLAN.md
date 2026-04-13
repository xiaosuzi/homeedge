# Phase 3: 用户体验优化 - 实现计划

## 📋 概述

Phase 3 目标：优化用户界面和体验，包括 Material Design 3 升级、深色模式、实时状态反馈、设置页面等，为用户提供直观、流畅的使用体验。

---

## 1️⃣ Material Design 3 UI 升级

### 1.1 配色方案

#### 亮色主题

```xml
<!-- res/values/colors.xml -->
<resources>
    <!-- Primary Colors -->
    <color name="md_theme_light_primary">#6750A4</color>
    <color name="md_theme_light_onPrimary">#FFFFFF</color>
    <color name="md_theme_light_primaryContainer">#EADDFF</color>
    <color name="md_theme_light_onPrimaryContainer">#21005D</color>

    <!-- Secondary Colors -->
    <color name="md_theme_light_secondary">#625B71</color>
    <color name="md_theme_light_onSecondary">#FFFFFF</color>
    <color name="md_theme_light_secondaryContainer">#E8DEF8</color>
    <color name="md_theme_light_onSecondaryContainer">#1D192B</color>

    <!-- Tertiary Colors -->
    <color name="md_theme_light_tertiary">#7D5260</color>
    <color name="md_theme_light_onTertiary">#FFFFFF</color>
    <color name="md_theme_light_tertiaryContainer">#FFD8E4</color>
    <color name="md_theme_light_onTertiaryContainer">#31111D</color>

    <!-- Error Colors -->
    <color name="md_theme_light_error">#B3261E</color>
    <color name="md_theme_light_onError">#FFFFFF</color>
    <color name="md_theme_light_errorContainer">#F9DEDC</color>
    <color name="md_theme_light_onErrorContainer">#410E0B</color>

    <!-- Background Colors -->
    <color name="md_theme_light_background">#FFFBFE</color>
    <color name="md_theme_light_onBackground">#1C1B1F</color>
    <color name="md_theme_light_surface">#FFFBFE</color>
    <color name="md_theme_light_onSurface">#1C1B1F</color>
    <color name="md_theme_light_surfaceVariant">#E7E0EC</color>
    <color name="md_theme_light_onSurfaceVariant">#49454F</color>

    <!-- Outline -->
    <color name="md_theme_light_outline">#79747E</color>
    <color name="md_theme_light_outlineVariant">#CAC4D0</color>

    <!-- Inverse -->
    <color name="md_theme_light_inverseSurface">#313033</color>
    <color name="md_theme_light_inverseOnSurface">#F4EFF4</color>
    <color name="md_theme_light_inversePrimary">#D0BCFF</color>
</resources>
```

#### 深色主题

```xml
<!-- res/values-night/colors.xml -->
<resources>
    <!-- Primary Colors -->
    <color name="md_theme_dark_primary">#D0BCFF</color>
    <color name="md_theme_dark_onPrimary">#381E72</color>
    <color name="md_theme_dark_primaryContainer">#4F378B</color>
    <color name="md_theme_dark_onPrimaryContainer">#EADDFF</color>

    <!-- Secondary Colors -->
    <color name="md_theme_dark_secondary">#CCC2DC</color>
    <color name="md_theme_dark_onSecondary">#332D41</color>
    <color name="md_theme_dark_secondaryContainer">#4A4458</color>
    <color name="md_theme_dark_onSecondaryContainer">#E8DEF8</color>

    <!-- Tertiary Colors -->
    <color name="md_theme_dark_tertiary">#EFB8C8</color>
    <color name="md_theme_dark_onTertiary">#492532</color>
    <color name="md_theme_dark_tertiaryContainer">#633B48</color>
    <color name="md_theme_dark_onTertiaryContainer">#FFD8E4</color>

    <!-- Error Colors -->
    <color name="md_theme_dark_error">#F2B8B5</color>
    <color name="md_theme_dark_onError">#601410</color>
    <color name="md_theme_dark_errorContainer">#8C1D18</color>
    <color name="md_theme_dark_onErrorContainer">#F9DEDC</color>

    <!-- Background Colors -->
    <color name="md_theme_dark_background">#1C1B1F</color>
    <color name="md_theme_dark_onBackground">#E6E1E5</color>
    <color name="md_theme_dark_surface">#1C1B1F</color>
    <color name="md_theme_dark_onSurface">#E6E1E5</color>
    <color name="md_theme_dark_surfaceVariant">#49454F</color>
    <color name="md_theme_dark_onSurfaceVariant">#CAC4D0</color>

    <!-- Outline -->
    <color name="md_theme_dark_outline">#938F99</color>
    <color name="md_theme_dark_outlineVariant">#49454F</color>

    <!-- Inverse -->
    <color name="md_theme_dark_inverseSurface">#E6E1E5</color>
    <color name="md_theme_dark_inverseOnSurface">#313033</color>
    <color name="md_theme_dark_inversePrimary">#6750A4</color>
</resources>
```

### 1.2 主题应用

#### MainActivity.java

```java
public class MainActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 启用 Material Design 3
        MaterialTheme3.applyTheme(this);
        
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        
        setupMaterialComponents();
    }
    
    private void setupMaterialComponents() {
        // 使用 Material 3 组件
        MaterialButton startButton = findViewById(R.id.startButton);
        MaterialButton stopButton = findViewById(R.id.stopButton);
        MaterialCardView statusCard = findViewById(R.id.statusCard);
        
        // 设置圆角
        startButton.setShapeAppearanceModel(
            ShapeAppearanceModel.builder()
                .setAllCorners(CornerFamily.ROUNDED, 20)
                .build()
        );
    }
}
```

### 1.3 主题切换

#### ThemeManager.java

```java
public class ThemeManager {
    private static final String PREFS_NAME = "ThemePrefs";
    private static final String KEY_THEME_MODE = "theme_mode";
    
    public enum ThemeMode {
        SYSTEM,    // 跟随系统
        LIGHT,     // 亮色
        DARK       // 深色
    }
    
    public static void applyTheme(Activity activity, ThemeMode mode) {
        AppCompatDelegate.setDefaultNightMode(
            getNightMode(mode)
        );
    }
    
    private static int getNightMode(ThemeMode mode) {
        switch (mode) {
            case LIGHT:
                return AppCompatDelegate.MODE_NIGHT_NO;
            case DARK:
                return AppCompatDelegate.MODE_NIGHT_YES;
            default:
                return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
    }
}
```

---

## 2️⃣ 深色模式支持

### 2.1 夜间模式资源

#### 创建目录结构

```
res/
├── values/           # 默认（亮色）
├── values-night/     # 深色模式
│   └── colors.xml    # 深色配色
└── values-land/     # 横屏特定
```

#### 深色模式适配

```xml
<!-- values-night/strings.xml -->
<resources>
    <string name="app_name">HomeEdge Remote</string>
    <string name="connection_status_connected">已连接</string>
    <string name="connection_status_disconnected">未连接</string>
    <string name="quality_low">流畅</string>
    <string name="quality_medium">标清</string>
    <string name="quality_high">高清</string>
</resources>
```

### 2.2 深色模式切换 UI

#### DarkModeToggle.java

```java
public class DarkModeToggle extends LinearLayout {
    private SwitchMaterial darkModeSwitch;
    
    public DarkModeToggle(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }
    
    private void init() {
        LayoutInflater.from(getContext())
            .inflate(R.layout.view_dark_mode_toggle, this, true);
        
        darkModeSwitch = findViewById(R.id.darkModeSwitch);
        
        // 读取当前设置
        SharedPreferences prefs = 
            getContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        int mode = prefs.getInt(KEY_THEME_MODE, ThemeMode.SYSTEM.ordinal());
        
        darkModeSwitch.setChecked(mode == ThemeMode.DARK.ordinal());
        
        // 监听切换
        darkModeSwitch.setOnCheckedChangeListener((button, isChecked) -> {
            ThemeMode newMode = isChecked ? 
                ThemeMode.DARK : ThemeMode.LIGHT;
            saveAndApplyTheme(newMode);
        });
    }
    
    private void saveAndApplyTheme(ThemeMode mode) {
        SharedPreferences prefs = 
            getContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit()
            .putInt(KEY_THEME_MODE, mode.ordinal())
            .apply();
        
        ThemeManager.applyTheme((Activity) getContext(), mode);
    }
}
```

### 2.3 状态栏适配

```java
public class StatusBarHelper {
    
    public static void setStatusBarColor(Activity activity, boolean isDarkMode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Window window = activity.getWindow();
            View decorView = window.getDecorView();
            
            if (isDarkMode) {
                decorView.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_DARK_STABLE
                );
            } else {
                decorView.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_LIGHT_STABLE
                );
            }
        }
    }
}
```

---

## 3️⃣ 连接状态实时反馈

### 3.1 连接状态指示器

#### ConnectionStatusView.java

```java
public class ConnectionStatusView extends LinearLayout {
    private MaterialCardView statusCard;
    private AnimatedStatusIcon statusIcon;
    private TextView statusText;
    private TextView qualityText;
    
    public enum ConnectionState {
        DISCONNECTED,    // 未连接
        CONNECTING,      // 连接中
        CONNECTED,       // 已连接
        RECONNECTING,    // 重连中
        ERROR            // 错误
    }
    
    public void setConnectionState(ConnectionState state) {
        switch (state) {
            case DISCONNECTED:
                statusIcon.setIcon(R.drawable.ic_cloud_off);
                statusIcon.stopAnimation();
                statusText.setText("未连接");
                statusText.setTextColor(getColor(R.color.error));
                statusCard.setStrokeColor(getColor(R.color.error));
                break;
                
            case CONNECTING:
                statusIcon.setIcon(R.drawable.ic_cloud_sync);
                statusIcon.startRotationAnimation();
                statusText.setText("连接中...");
                statusText.setTextColor(getColor(R.color.primary));
                break;
                
            case CONNECTED:
                statusIcon.setIcon(R.drawable.ic_cloud_done);
                statusIcon.stopAnimation();
                statusText.setText("已连接");
                statusText.setTextColor(getColor(R.color.success));
                statusCard.setStrokeColor(getColor(R.color.success));
                break;
                
            case RECONNECTING:
                statusIcon.setIcon(R.drawable.ic_cloud_sync);
                statusIcon.startPulseAnimation();
                statusText.setText("重连中...");
                statusText.setTextColor(getColor(R.color.warning));
                break;
                
            case ERROR:
                statusIcon.setIcon(R.drawable.ic_error);
                statusIcon.startShakeAnimation();
                statusText.setText("连接错误");
                statusText.setTextColor(getColor(R.color.error));
                break;
        }
    }
    
    public void setNetworkQuality(String quality, int rtt) {
        qualityText.setText(String.format("%s | %dms", quality, rtt));
    }
}
```

### 3.2 实时性能指标显示

#### PerformanceBadge.java

```java
public class PerformanceBadge extends CardView {
    private TextView fpsText;
    private TextView bitrateText;
    private TextView latencyText;
    
    public void updateMetrics(int fps, int bitrate, int latency) {
        fpsText.setText(String.format("FPS: %d", fps));
        bitrateText.setText(String.format("%dkbps", bitrate / 1000));
        latencyText.setText(String.format("%dms", latency));
        
        // 颜色编码
        updateColors(fps, latency);
    }
    
    private void updateColors(int fps, int latency) {
        int fpsColor = fps >= 24 ? R.color.success :
                       fps >= 15 ? R.color.warning : R.color.error;
        
        int latencyColor = latency < 100 ? R.color.success :
                          latency < 300 ? R.color.warning : R.color.error;
        
        fpsText.setTextColor(getContext().getColor(fpsColor));
        latencyText.setTextColor(getContext().getColor(latencyColor));
    }
}
```

### 3.3 Toast 和 Snackbar 反馈

```java
public class FeedbackHelper {
    
    public static void showConnectionSuccess(Context context) {
        Snackbar.make(
            ((Activity) context).findViewById(android.R.id.content),
            "已成功连接到服务器",
            Snackbar.LENGTH_SHORT
        )
        .setBackgroundTint(context.getColor(R.color.success))
        .setTextColor(Color.WHITE)
        .show();
    }
    
    public static void showConnectionError(Context context, String message) {
        Snackbar.make(
            ((Activity) context).findViewById(android.R.id.content),
            "连接失败: " + message,
            Snackbar.LENGTH_LONG
        )
        .setBackgroundTint(context.getColor(R.color.error))
        .setTextColor(Color.WHITE)
        .setAction("重试", v -> {
            // 触发重连
        })
        .setActionTextColor(Color.WHITE)
        .show();
    }
    
    public static void showQualityChanged(Context context, String quality) {
        Snackbar.make(
            ((Activity) context).findViewById(android.R.id.content),
            "画质已调整为: " + quality,
            Snackbar.LENGTH_SHORT
        )
        .setBackgroundTint(context.getColor(R.color.primary))
        .setTextColor(Color.WHITE)
        .show();
    }
}
```

---

## 4️⃣ 画质切换按钮

### 4.1 画质选择器

#### QualitySelectorBottomSheet.java

```java
public class QualitySelectorBottomSheet extends BottomSheetDialogFragment {
    
    @Override
    public View onCreateView(LayoutInflater inflater, 
                             ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(
            R.layout.bottom_sheet_quality_selector, 
            container, 
            false
        );
        
        setupQualityOptions(view);
        return view;
    }
    
    private void setupQualityOptions(View view) {
        RadioGroup qualityGroup = view.findViewById(R.id.qualityGroup);
        
        // 获取当前画质
        int currentQuality = getCurrentQuality();
        
        // 设置选项
        qualityGroup.setOnCheckedChangeListener((group, checkedId) -> {
            int quality;
            switch (checkedId) {
                case R.id.qualityLow:
                    quality = BandwidthAdaptor.QualityLevel.LOW.ordinal();
                    break;
                case R.id.qualityMedium:
                    quality = BandwidthAdaptor.QualityLevel.MEDIUM.ordinal();
                    break;
                case R.id.qualityHigh:
                    quality = BandwidthAdaptor.QualityLevel.HIGH.ordinal();
                    break;
                case R.id.qualityAuto:
                default:
                    quality = -1; // 自动
                    break;
            }
            
            setQuality(quality);
            dismiss();
        });
        
        // 默认选中
        if (currentQuality == -1) {
            qualityGroup.check(R.id.qualityAuto);
        } else {
            qualityGroup.check(getRadioIdForQuality(currentQuality));
        }
    }
}
```

#### bottom_sheet_quality_selector.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:orientation="vertical"
    android:padding="24dp">

    <TextView
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:text="选择画质"
        android:textSize="24sp"
        android:textStyle="bold"
        android:textColor="?attr/colorOnSurface"/>

    <TextView
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:layout_marginTop="8dp"
        android:text="画质越高，画面越清晰，消耗流量越多"
        android:textSize="14sp"
        android:textColor="?attr/colorOnSurfaceVariant"/>

    <RadioGroup
        android:id="@+id/qualityGroup"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginTop="24dp"
        android:orientation="vertical">

        <com.google.android.material.radiobutton.MaterialRadioButton
            android:id="@+id/qualityAuto"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="自动（推荐）"
            android:padding="16dp"/>

        <com.google.android.material.radiobutton.MaterialRadioButton
            android:id="@+id/qualityLow"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="流畅（省流量）"
            android:padding="16dp"/>

        <com.google.android.material.radiobutton.MaterialRadioButton
            android:id="@+id/qualityMedium"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="标清（平衡）"
            android:padding="16dp"/>

        <com.google.android.material.radiobutton.MaterialRadioButton
            android:id="@+id/qualityHigh"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="高清（高质量）"
            android:padding="16dp"/>
    </RadioGroup>

</LinearLayout>
```

### 4.2 画质快捷切换按钮

#### QuickQualityToggle.java

```java
public class QuickQualityToggle extends IconButton {
    private PopupMenu qualityMenu;
    
    public QuickQualityToggle(Context context) {
        super(context);
        init();
    }
    
    private void init() {
        setIconResource(R.drawable.ic_hd);
        setTooltipText("画质设置");
        
        setupMenu();
        
        setOnClickListener(v -> qualityMenu.show());
    }
    
    private void setupMenu() {
        qualityMenu = new PopupMenu(getContext(), this);
        
        qualityMenu.getMenu().add(0, MENU_AUTO, 0, "自动");
        qualityMenu.getMenu().add(0, MENU_LOW, 1, "流畅");
        qualityMenu.getMenu().add(0, MENU_MEDIUM, 2, "标清");
        qualityMenu.getMenu().add(0, MENU_HIGH, 3, "高清");
        
        qualityMenu.setOnMenuItemClickListener(item -> {
            int quality = -1;
            int iconRes = R.drawable.ic_hd;
            
            switch (item.getItemId()) {
                case MENU_LOW:
                    quality = BandwidthAdaptor.QualityLevel.LOW.ordinal();
                    iconRes = R.drawable.ic_sd;
                    break;
                case MENU_MEDIUM:
                    quality = BandwidthAdaptor.QualityLevel.MEDIUM.ordinal();
                    iconRes = R.drawable.ic_hd;
                    break;
                case MENU_HIGH:
                    quality = BandwidthAdaptor.QualityLevel.HIGH.ordinal();
                    iconRes = R.drawable.ic_fhd;
                    break;
                default:
                    iconRes = R.drawable.ic_auto;
            }
            
            setIconResource(iconRes);
            setQuality(quality);
            
            return true;
        });
    }
}
```

---

## 5️⃣ 设置页面

### 5.1 设置页面布局

#### SettingsActivity.java

```java
public class SettingsActivity extends AppCompatActivity {
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        MaterialTheme3.applyTheme(this);
        
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        
        setupToolbar();
        setupPreferenceScreen();
    }
    
    private void setupPreferenceScreen() {
        // 连接设置
        PreferenceCategory connectionCategory = 
            findPreference("connection_category");
        
        // 画质设置
        PreferenceCategory qualityCategory = 
            findPreference("quality_category");
        
        // 主题设置
        PreferenceCategory themeCategory = 
            findPreference("theme_category");
        
        // 关于
        PreferenceCategory aboutCategory = 
            findPreference("about_category");
    }
}
```

#### activity_settings.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<androidx.coordinatorlayout.widget.CoordinatorLayout
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent">

    <com.google.android.material.appbar.AppBarLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content">

        <com.google.android.material.appbar.MaterialToolbar
            android:id="@+id/toolbar"
            android:layout_width="match_parent"
            android:layout_height="?attr/actionBarSize"
            app:navigationIcon="@drawable/ic_back"
            app:title="设置"/>

    </com.google.android.material.appbar.AppBarLayout>

    <androidx.core.widget.NestedScrollView
        android:layout_width="match_parent"
        android:layout_height="match_parent"
        app:layout_behavior="@string/appbar_scrolling_view_behavior">

        <LinearLayout
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:orientation="vertical"
            android:padding="16dp">

            <!-- 连接设置 -->
            <TextView
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:text="连接"
                android:textColor="?attr/colorPrimary"
                android:textSize="14sp"
                android:textStyle="bold"/>

            <com.google.android.material.card.MaterialCardView
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="8dp"
                app:cardElevation="0dp"
                app:strokeWidth="1dp">

                <LinearLayout
                    android:layout_width="match_parent"
                    android:layout_height="wrap_content"
                    android:orientation="vertical">

                    <!-- 服务器地址 -->
                    <LinearLayout
                        android:id="@+id/serverAddressItem"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:orientation="horizontal"
                        android:padding="16dp"
                        android:background="?attr/selectableItemBackground">

                        <LinearLayout
                            android:layout_width="0dp"
                            android:layout_height="wrap_content"
                            android:layout_weight="1"
                            android:orientation="vertical">

                            <TextView
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="服务器地址"
                                android:textSize="16sp"/>

                            <TextView
                                android:id="@+id/serverAddressValue"
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="ws://localhost:3001"
                                android:textSize="14sp"
                                android:textColor="?attr/colorOnSurfaceVariant"/>

                        </LinearLayout>

                    </LinearLayout>

                    <View
                        android:layout_width="match_parent"
                        android:layout_height="1dp"
                        android:layout_marginStart="16dp"
                        android:background="?attr/colorOutlineVariant"/>

                    <!-- 自动重连 -->
                    <LinearLayout
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:orientation="horizontal"
                        android:padding="16dp"
                        android:gravity="center_vertical">

                        <LinearLayout
                            android:layout_width="0dp"
                            android:layout_height="wrap_content"
                            android:layout_weight="1"
                            android:orientation="vertical">

                            <TextView
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="自动重连"
                                android:textSize="16sp"/>

                            <TextView
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="连接断开时自动重连"
                                android:textSize="14sp"
                                android:textColor="?attr/colorOnSurfaceVariant"/>

                        </LinearLayout>

                        <com.google.android.material.switchmaterial.SwitchMaterial
                            android:id="@+id/autoReconnectSwitch"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:checked="true"/>

                    </LinearLayout>

                </LinearLayout>

            </com.google.android.material.card.MaterialCardView>

            <!-- 画质设置 -->
            <TextView
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:layout_marginTop="24dp"
                android:text="画质"
                android:textColor="?attr/colorPrimary"
                android:textSize="14sp"
                android:textStyle="bold"/>

            <com.google.android.material.card.MaterialCardView
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="8dp"
                app:cardElevation="0dp"
                app:strokeWidth="1dp">

                <LinearLayout
                    android:layout_width="match_parent"
                    android:layout_height="wrap_content"
                    android:orientation="vertical">

                    <!-- 画质模式 -->
                    <LinearLayout
                        android:id="@+id/qualityModeItem"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:orientation="horizontal"
                        android:padding="16dp"
                        android:background="?attr/selectableItemBackground">

                        <LinearLayout
                            android:layout_width="0dp"
                            android:layout_height="wrap_content"
                            android:layout_weight="1"
                            android:orientation="vertical">

                            <TextView
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="画质模式"
                                android:textSize="16sp"/>

                            <TextView
                                android:id="@+id/qualityModeValue"
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="自动"
                                android:textSize="14sp"
                                android:textColor="?attr/colorOnSurfaceVariant"/>

                        </LinearLayout>

                    </LinearLayout>

                    <View
                        android:layout_width="match_parent"
                        android:layout_height="1dp"
                        android:layout_marginStart="16dp"
                        android:background="?attr/colorOutlineVariant"/>

                    <!-- 帧率限制 -->
                    <LinearLayout
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:orientation="horizontal"
                        android:padding="16dp"
                        android:gravity="center_vertical">

                        <LinearLayout
                            android:layout_width="0dp"
                            android:layout_height="wrap_content"
                            android:layout_weight="1"
                            android:orientation="vertical">

                            <TextView
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="帧率限制"
                                android:textSize="16sp"/>

                            <TextView
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="最高 30 FPS"
                                android:textSize="14sp"
                                android:textColor="?attr/colorOnSurfaceVariant"/>

                        </LinearLayout>

                        <com.google.android.material.slider.Slider
                            android:id="@+id/fpsSlider"
                            android:layout_width="150dp"
                            android:layout_height="wrap_content"
                            android:valueFrom="15"
                            android:valueTo="30"
                            android:stepSize="5"
                            android:value="30"/>

                    </LinearLayout>

                </LinearLayout>

            </com.google.android.material.card.MaterialCardView>

            <!-- 主题设置 -->
            <TextView
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:layout_marginTop="24dp"
                android:text="外观"
                android:textColor="?attr/colorPrimary"
                android:textSize="14sp"
                android:textStyle="bold"/>

            <com.google.android.material.card.MaterialCardView
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="8dp"
                app:cardElevation="0dp"
                app:strokeWidth="1dp">

                <LinearLayout
                    android:layout_width="match_parent"
                    android:layout_height="wrap_content"
                    android:orientation="vertical">

                    <!-- 深色模式 -->
                    <LinearLayout
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:orientation="horizontal"
                        android:padding="16dp"
                        android:gravity="center_vertical">

                        <LinearLayout
                            android:layout_width="0dp"
                            android:layout_height="wrap_content"
                            android:layout_weight="1"
                            android:orientation="vertical">

                            <TextView
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="深色模式"
                                android:textSize="16sp"/>

                            <TextView
                                android:id="@+id/darkModeValue"
                                android:layout_width="wrap_content"
                                android:layout_height="wrap_content"
                                android:text="跟随系统"
                                android:textSize="14sp"
                                android:textColor="?attr/colorOnSurfaceVariant"/>

                        </LinearLayout>

                        <com.google.android.material.materialswitch.MaterialSwitch
                            android:id="@+id/darkModeSwitch"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"/>

                    </LinearLayout>

                </LinearLayout>

            </com.google.android.material.card.MaterialCardView>

            <!-- 关于 -->
            <TextView
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:layout_marginTop="24dp"
                android:text="关于"
                android:textColor="?attr/colorPrimary"
                android:textSize="14sp"
                android:textStyle="bold"/>

            <com.google.android.material.card.MaterialCardView
                android:layout_width="match_parent"
                android:layout_height="wrap_content"
                android:layout_marginTop="8dp"
                app:cardElevation="0dp"
                app:strokeWidth="1dp">

                <LinearLayout
                    android:layout_width="match_parent"
                    android:layout_height="wrap_content"
                    android:orientation="vertical">

                    <!-- 版本 -->
                    <LinearLayout
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:orientation="horizontal"
                        android:padding="16dp">

                        <TextView
                            android:layout_width="0dp"
                            android:layout_height="wrap_content"
                            android:layout_weight="1"
                            android:text="版本"
                            android:textSize="16sp"/>

                        <TextView
                            android:id="@+id/versionText"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:text="v2.0.0"
                            android:textSize="14sp"
                            android:textColor="?attr/colorOnSurfaceVariant"/>

                    </LinearLayout>

                </LinearLayout>

            </com.google.android.material.card.MaterialCardView>

        </LinearLayout>

    </androidx.core.widget.NestedScrollView>

</androidx.coordinatorlayout.widget.CoordinatorLayout>
```

### 5.2 设置数据管理

#### PreferencesManager.java

```java
public class PreferencesManager {
    private static final String PREFS_NAME = "HomeEdgeSettings";
    
    // Keys
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_AUTO_RECONNECT = "auto_reconnect";
    private static final String KEY_QUALITY_MODE = "quality_mode";
    private static final String KEY_FPS_LIMIT = "fps_limit";
    private static final String KEY_DARK_MODE = "dark_mode";
    
    private SharedPreferences prefs;
    
    public PreferencesManager(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    }
    
    public String getServerUrl() {
        return prefs.getString(KEY_SERVER_URL, "ws://localhost:3001");
    }
    
    public void setServerUrl(String url) {
        prefs.edit().putString(KEY_SERVER_URL, url).apply();
    }
    
    public boolean isAutoReconnect() {
        return prefs.getBoolean(KEY_AUTO_RECONNECT, true);
    }
    
    public void setAutoReconnect(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_RECONNECT, enabled).apply();
    }
    
    public int getQualityMode() {
        return prefs.getInt(KEY_QUALITY_MODE, -1); // -1 = Auto
    }
    
    public void setQualityMode(int mode) {
        prefs.edit().putInt(KEY_QUALITY_MODE, mode).apply();
    }
    
    public int getFpsLimit() {
        return prefs.getInt(KEY_FPS_LIMIT, 30);
    }
    
    public void setFpsLimit(int fps) {
        prefs.edit().putInt(KEY_FPS_LIMIT, fps).apply();
    }
    
    public ThemeManager.ThemeMode getDarkMode() {
        int ordinal = prefs.getInt(KEY_DARK_MODE, ThemeManager.ThemeMode.SYSTEM.ordinal());
        return ThemeManager.ThemeMode.values()[ordinal];
    }
    
    public void setDarkMode(ThemeManager.ThemeMode mode) {
        prefs.edit().putInt(KEY_DARK_MODE, mode.ordinal()).apply();
    }
}
```

---

## 6️⃣ 使用教程和帮助

### 6.1 首次使用引导

#### OnboardingActivity.java

```java
public class OnboardingActivity extends AppCompatActivity {
    
    private ViewPager2 viewPager;
    private MaterialButton nextButton;
    private MaterialButton skipButton;
    private TabLayout tabIndicator;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        MaterialTheme3.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);
        
        setupViews();
        setupOnboardingPages();
    }
    
    private void setupOnboardingPages() {
        List<OnboardingPage> pages = new ArrayList<>();
        
        pages.add(new OnboardingPage(
            R.drawable.onboarding_welcome,
            "欢迎使用 HomeEdge",
            "通过 WebRTC 技术，实现 Android 设备的远程控制"
        ));
        
        pages.add(new OnboardingPage(
            R.drawable.onboarding_permissions,
            "权限申请",
            "需要以下权限来实现远程控制功能"
        ));
        
        pages.add(new OnboardingPage(
            R.drawable.onboarding_ready,
            "准备就绪",
            "开始使用 HomeEdge Remote"
        ));
        
        OnboardingAdapter adapter = new OnboardingAdapter(pages);
        viewPager.setAdapter(adapter);
        
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                updateButtonState(position);
            }
        });
    }
    
    private void updateButtonState(int position) {
        if (position == pages.size() - 1) {
            nextButton.setText("开始使用");
            skipButton.setVisibility(View.GONE);
        } else {
            nextButton.setText("下一步");
            skipButton.setVisibility(View.VISIBLE);
        }
        
        tabIndicator.selectTab(tabIndicator.getTabAt(position));
    }
}
```

#### activity_onboarding.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<androidx.constraintlayout.widget.ConstraintLayout
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent">

    <androidx.viewpager2.widget.ViewPager2
        android:id="@+id/viewPager"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        app:layout_constraintTop_toTopOf="parent"
        app:layout_constraintBottom_toTopOf="@id/buttonContainer"/>

    <com.google.android.material.tabs.TabLayout
        android:id="@+id/tabIndicator"
        android:layout_width="wrap_content"
        android:layout_height="wrap_content"
        android:layout_marginTop="16dp"
        app:layout_constraintTop_toBottomOf="@id/viewPager"
        app:layout_constraintStart_toStartOf="parent"
        app:layout_constraintEnd_toEndOf="parent"
        app:tabBackground="@drawable/tab_selector"
        app:tabGravity="center"
        app:tabIndicatorHeight="0dp"/>

    <LinearLayout
        android:id="@+id/buttonContainer"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="horizontal"
        android:padding="24dp"
        app:layout_constraintBottom_toBottomOf="parent">

        <com.google.android.material.button.MaterialButton
            android:id="@+id/skipButton"
            style="@style/Widget.Material3.Button.TextButton"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:text="跳过"/>

        <View
            android:layout_width="0dp"
            android:layout_height="0dp"
            android:layout_weight="1"/>

        <com.google.android.material.button.MaterialButton
            android:id="@+id/nextButton"
            android:layout_width="wrap_content"
            android:layout_height="wrap_content"
            android:text="下一步"/>

    </LinearLayout>

</androidx.constraintlayout.widget.ConstraintLayout>
```

### 6.2 帮助页面

#### HelpActivity.java

```java
public class HelpActivity extends AppCompatActivity {
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        MaterialTheme3.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_help);
        
        setupToolbar();
        setupFaqItems();
    }
    
    private void setupFaqItems() {
        List<FaqItem> faqs = new ArrayList<>();
        
        faqs.add(new FaqItem(
            "如何连接设备？",
            "在主界面点击「开始」按钮，应用将自动连接到配置的服务器。"
        ));
        
        faqs.add(new FaqItem(
            "为什么无法连接？",
            "请检查：\n1. 服务器地址是否正确\n2. 网络是否可用\n3. 服务器是否正常运行"
        ));
        
        faqs.add(new FaqItem(
            "如何调整画质？",
            "点击画质图标或进入设置页面，选择画质模式。自动模式会根据网络状况自动调整。"
        ));
        
        faqs.add(new FaqItem(
            "为什么画面延迟很高？",
            "可能原因：\n1. 网络状况不佳\n2. 画质设置过高\n3. 服务器负载过高"
        ));
        
        faqs.add(new FaqItem(
            "如何节省电量？",
            "1. 使用省电模式\n2. 降低画质\n3. 降低帧率\n4. 屏幕熄灭时自动降低码率"
        ));
        
        // 显示 FAQ
        RecyclerView faqList = findViewById(R.id.faqList);
        faqList.setAdapter(new FaqAdapter(faqs));
    }
}
```

---

## 📂 实现文件清单

| 文件 | 说明 |
|------|------|
| `ThemeManager.java` | 主题管理器 |
| `DarkModeToggle.java` | 深色模式切换组件 |
| `StatusBarHelper.java` | 状态栏辅助类 |
| `ConnectionStatusView.java` | 连接状态视图 |
| `PerformanceBadge.java` | 性能指标徽章 |
| `FeedbackHelper.java` | 用户反馈辅助类 |
| `QualitySelectorBottomSheet.java` | 画质选择底部表单 |
| `QuickQualityToggle.java` | 画质快捷切换按钮 |
| `SettingsActivity.java` | 设置页面 |
| `PreferencesManager.java` | 设置数据管理 |
| `OnboardingActivity.java` | 首次使用引导 |
| `HelpActivity.java` | 帮助页面 |
| `colors.xml` | 亮色主题配色 |
| `values-night/colors.xml` | 深色主题配色 |
| `activity_settings.xml` | 设置页面布局 |
| `activity_onboarding.xml` | 引导页面布局 |
| `bottom_sheet_quality_selector.xml` | 画质选择器布局 |

---

## 🧪 测试计划

### UI 测试

1. **主题切换测试**
   - 亮色 → 深色 → 系统
   - 切换平滑过渡

2. **组件适配测试**
   - 所有组件在两种主题下都正常显示
   - 文字对比度符合 WCAG 标准

3. **连接状态测试**
   - 各种状态的视觉反馈
   - 动画流畅性

### 功能测试

1. **设置保存测试**
   - 重启应用后设置保留
   - 设置正确应用到系统

2. **引导流程测试**
   - 首次启动显示引导
   - 跳过和完成流程

---

## ⏱️ 时间估算

| 任务 | 预计时间 | 依赖 |
|------|---------|------|
| Material Design 3 UI | 6小时 | 无 |
| 深色模式支持 | 4小时 | MD3 UI |
| 连接状态反馈 | 3小时 | 无 |
| 画质切换 | 4小时 | Phase 2 |
| 设置页面 | 5小时 | 无 |
| 引导和帮助 | 4小时 | 无 |
| 测试和优化 | 6小时 | 所有功能 |
| **总计** | **32小时** | |

---

## 风险评估

| 风险 | 影响 | 概率 | 缓解措施 |
|------|------|------|---------|
| 深色模式适配不完整 | 中 | 中 | 全面测试两种主题 |
| 动画性能问题 | 低 | 低 | 使用硬件加速 |
| 主题切换闪烁 | 中 | 中 | 使用无缝切换 |

---

**文档版本**: 1.0  
**创建日期**: 2024年  
**负责人**: AI Assistant  
**状态**: Phase 3 计划完成
