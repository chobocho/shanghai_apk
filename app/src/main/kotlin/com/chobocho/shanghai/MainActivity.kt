package com.chobocho.shanghai

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * 세계여행 마작 웹 게임(assets/shanghai.html, 단일 파일)을 전체 화면 WebView 로 감싸는 유일한 화면.
 * 구조는 onecard_apk 의 MainActivity 를 따른다.
 *
 * 설계 요점
 *  - 에셋은 file:// 이 아니라 https://appassets.androidplatform.net/ 출처로 제공한다.
 *    file:// 출처는 localStorage 의 출처 구분이 불안정하고 보안상 권장되지 않는다.
 *    WebViewAssetLoader 가 요청을 가로채 APK 안의 에셋을 돌려주므로 네트워크는 쓰지 않는다
 *    (INTERNET 권한도 없다).
 *  - 회전/폴드 전환은 매니페스트의 configChanges 로 Activity 재생성을 막아 하던 판을 유지한다.
 *  - 게임 CSS 가 viewport-fit=cover + env(safe-area-inset-*) 로 노치를 직접 피하므로
 *    네이티브 쪽에서는 여백을 주지 않고 화면 끝까지(edge-to-edge) 그린다.
 *  - 종료는 게임이 정한다. 뒤로 가기는 열린 창을 닫거나 "게임을 종료할까요?" 를 묻고,
 *    종료를 고르면 [BRIDGE_NAME].postMessage("exit") 로 알려 온다.
 *
 * 통로의 약속은 shanghai 의 src/bridge.ts 에 적혀 있다.
 */
class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView

    @SuppressLint("SetJavaScriptEnabled") // 로드 대상이 APK 에 내장된 우리 HTML 뿐이라 안전하다.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setUpFullScreenWindow()

        // 디버그 빌드에서만 PC 크롬의 chrome://inspect 로 WebView 를 검사·프로파일할 수 있게 한다.
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        // /assets/ 경로 요청을 APK 의 assets 폴더로 연결한다.
        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            // HTML 이 그려지기 전까지 바탕색을 보여 흰 화면 번쩍임을 막는다.
            setBackgroundColor(getColor(R.color.night_blue))
            // 캔버스 게임이라 스크롤바·오버스크롤 효과·길게 눌러 선택이 모두 방해만 된다.
            overScrollMode = WebView.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            isLongClickable = false
            isHapticFeedbackEnabled = false
            setOnLongClickListener { true }

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true                  // localStorage (설정·별·기록·캐릭터)
                mediaPlaybackRequiresUserGesture = false  // 배경 음악·효과음(WebAudio) 즉시 재생
                // 에셋은 AssetLoader 로만 제공하므로 파일/콘텐츠 직접 접근은 모두 끈다.
                allowFileAccess = false
                allowContentAccess = false
                setSupportZoom(false)
                builtInZoomControls = false
                // 시스템 글꼴 크기 설정이 캔버스 UI 배치를 깨지 않도록 100% 로 고정한다.
                textZoom = 100
            }

            webViewClient = GameWebViewClient(assetLoader)
        }
        setContentView(webView)

        // 게임 → 앱 종료 요청 통로. 페이지를 불러오기 전에 등록해야 첫 문서부터 window.ShanghaiApp 이 생긴다.
        installExitBridge()

        // 화면 상태만 복원되는 경우 WebView 상태를 되살리고, 그 외(첫 실행 등)에는 게임을 새로 로드한다.
        if (savedInstanceState == null || webView.restoreState(savedInstanceState) == null) {
            webView.loadUrl(GAME_URL)
        }

        registerBackHandler()
    }

    /**
     * 시스템 바를 숨긴 몰입 모드 + 노치 영역까지 그리기.
     * 가장자리를 쓸어 넘기면 바가 잠깐 나타났다가 다시 숨는다.
     */
    private fun setUpFullScreenWindow() {
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // 노치(디스플레이 컷아웃) 영역까지 창을 확장한다.
        // ALWAYS 는 API 30+, 그 이전(28~29)은 SHORT_EDGES 가 최선이다.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
            }
        }
        // 플레이 중 화면이 꺼지지 않게 한다 (짝을 찾는 동안 터치가 없다).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /**
     * window.ShanghaiApp 을 주입한다. 게임은 이것이 있으면 "앱 안" 으로 보고 종료를 이 통로로 부탁한다.
     *
     * addJavascriptInterface 대신 WebMessageListener 를 쓰는 이유: 허용 출처(우리 에셋 도메인)를
     * 정해 둘 수 있어, 혹시 다른 출처의 문서가 열려도 그 문서에는 통로가 생기지 않는다.
     * 기능이 없는 오래된 WebView 에서는 통로 없이 웹과 똑같이 동작하고, 닫을 창이 없을 때의
     * 뒤로 가기는 묻지 않고 바로 종료한다. 그래서 기능 확인 실패는 오류가 아니다.
     */
    private fun installExitBridge() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(
            webView, BRIDGE_NAME, setOf(GAME_ORIGIN),
        ) { _, message, _, isMainFrame, _ ->
            // UI 스레드에서 불린다. 최상위 문서의 것만 받는다. finish() 는 onPause → onDestroy 를 밟으므로
            // WebView 가 저장소를 정상적으로 기록한다 (killProcess 처럼 프로세스를 끊지 않는다).
            if (isMainFrame && message.data == MSG_EXIT) finish()
        }
    }

    /**
     * 뒤로 가기는 게임에 맡긴다: window.shanghaiBack() (shanghai 의 src/input.ts) 이
     *  - 열린 창(설정·도움말 등)을 닫거나 판을 멈추거나 종료 질문을 띄우면 "done",
     *  - 종료 질문 중이거나 아직 읽는 중이면 "exit" 를 돌려준다.
     * 함수가 없거나(로드 전) "done" 이 아니면 그냥 종료한다.
     * 단일 페이지 게임이라 WebView 히스토리(goBack)는 쓰지 않는다.
     */
    private fun registerBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(BACK_SCRIPT) { result ->
                    // 결과는 JSON 으로 직렬화된 값이다: 문자열이면 따옴표가 붙은 "\"done\"".
                    if (result != DONE_JSON && !isFinishing) finish()
                }
            }
        })
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // 알림창·다이얼로그를 다녀오면 시스템 바가 다시 나타나므로 포커스를 얻을 때마다 숨긴다.
        if (hasFocus) hideSystemBars()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume() // 페이지에 visibilitychange(visible) 전달 → 게임이 소리를 재개
    }

    override fun onPause() {
        // 페이지에 visibilitychange(hidden) 전달 → 게임이 판과 배경 음악을 멈춘다.
        webView.onPause()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        // WebView 는 Activity 컨텍스트를 붙잡으므로 뷰 트리에서 떼어 낸 뒤 파괴해 누수를 막는다.
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }

    /**
     * 에셋 요청은 APK 에서 돌려준다. 그 밖의 요청은 INTERNET 권한이 없어 나가지 못한다.
     * 다른 주소로 이동하려 하면 외부 브라우저에 넘긴다.
     * (현재 게임에는 외부 링크가 없지만, 추후 추가되어도 앱 안에서 임의 웹 페이지가 열리지 않게 한다.)
     */
    private inner class GameWebViewClient(
        private val assetLoader: WebViewAssetLoader,
    ) : WebViewClient() {

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url) // 에셋이 아니면 null

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.url.host == WebViewAssetLoader.DEFAULT_DOMAIN) return false // 우리 게임
            try {
                startActivity(Intent(Intent.ACTION_VIEW, request.url))
            } catch (_: ActivityNotFoundException) {
                // 처리할 앱이 없으면 조용히 무시한다.
            }
            return true
        }

        /**
         * 조이패드의 단추는 게임(Gamepad API)만 쓴다. 페이지가 처리하지 않은 누름은 WebView 가 여기로 돌려주는데,
         * 그대로 두면 안드로이드가 B 단추를 "뒤로 가기"로도 바꿔 두 단계씩 물러난다. 그래서 버린다.
         */
        override fun onUnhandledKeyEvent(view: WebView, event: KeyEvent) {
            if (!KeyEvent.isGamepadButton(event.keyCode)) super.onUnhandledKeyEvent(view, event)
        }

        /** 메모리가 모자라 웹 화면의 프로세스가 죽으면, 앱까지 함께 죽지 않고 처음 화면부터 다시 연다. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (!isFinishing) {
                finish()
                startActivity(
                    Intent(this@MainActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                )
            }
            return true
        }
    }

    private companion object {
        /** 통로를 허용할 출처(스킴+호스트). 호스트는 [WebViewAssetLoader.DEFAULT_DOMAIN] 과 같다. */
        const val GAME_ORIGIN = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}"

        /** 에셋 로더가 제공하는 게임 주소. */
        const val GAME_URL = "$GAME_ORIGIN/assets/shanghai.html"

        /** 게임 쪽(shanghai 의 src/bridge.ts)이 찾는 전역 객체 이름. */
        const val BRIDGE_NAME = "ShanghaiApp"

        /** 게임이 종료를 요청할 때 보내는 문자열. */
        const val MSG_EXIT = "exit"

        /** 뒤로 가기 때 실행할 스크립트. 게임이 아직 없으면 'none' 을 돌려 종료되게 한다. */
        const val BACK_SCRIPT = "window.shanghaiBack ? window.shanghaiBack() : 'none'"

        /** evaluateJavascript 가 돌려주는 JSON 문자열 "done". */
        const val DONE_JSON = "\"done\""
    }
}
