mod board;
mod config;

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Mutex;

use board::BoardFault;
use config::{DesktopConfig, DesktopState};
use serde::Serialize;
use tauri::Manager;

static BOARD_LOCK: Mutex<()> = Mutex::new(());
static SETTINGS_REQUESTED: AtomicBool = AtomicBool::new(false);

const CHROME_HEIGHT: f64 = 40.0;

fn board_script(config: &DesktopConfig) -> String {
    let mut script = String::from(
        r#"(function(){function go(action){location.href="https://desktop.kanban.local/"+action;}function report(){if(location.protocol==="data:"||location.hostname==="desktop.kanban.local")return;if(document.getElementById("app"))return;var title=document.title||"";var text=(document.body&&document.body.innerText||"").slice(0,500);var hit=/404 Not Found|403 Forbidden|500 Internal|502 Bad Gateway|503 Service|504 Gateway/i.test(title+" "+text)||(/nginx\/\d/i.test(text)&&/not found|bad gateway|error/i.test(text));if(!hit)return;var code=(title.match(/\b[45]\d\d\b/)||text.match(/\b[45]\d\d\b/)||["404"])[0];location.replace("https://desktop.kanban.local/page-fault?code="+code+"&url="+encodeURIComponent(location.href));}document.addEventListener("keydown",function(e){if(e.key==="Escape"&&window.__boardFullscreen){e.preventDefault();e.stopPropagation();go("exit-fullscreen");}},true);if(document.readyState==="loading")document.addEventListener("DOMContentLoaded",report);else report();})();"#,
    );
    let app_id = config.app_id.trim();
    let page_id = config.page_id.trim();
    if app_id.is_empty() || page_id.is_empty() {
        return script;
    }
    let app_js = serde_json::to_string(app_id).unwrap_or_else(|_| "\"\"".into());
    let page_js = serde_json::to_string(page_id).unwrap_or_else(|_| "\"\"".into());
    script.push_str(&format!(
        r#"(function(){{
  var preset={{selectAppInfo:{{id:{app_js},showHeader:true}},selectPageId:{page_js}}};
  var current={{}};
  Object.defineProperty(window,"_config",{{
    configurable:true,enumerable:true,
    get:function(){{return current;}},
    set:function(v){{current=(v&&typeof v==="object")?v:{{}};current.flexSpecificApp=preset;}}
  }});
  current.flexSpecificApp=preset;
}})();"#
    ));
    script
}

fn layout_board(app: &tauri::AppHandle) {
    let Some(chrome) = app.get_webview("chrome") else {
        return;
    };
    let Some(window) = app.get_window("board") else {
        return;
    };
    let Ok(size) = window.inner_size() else {
        return;
    };
    if size.width == 0 || size.height == 0 {
        return;
    }
    let scale = window.scale_factor().unwrap_or(1.0).max(1.0);
    let fullscreen = window.is_fullscreen().unwrap_or(false);
    let top = if fullscreen {
        let _ = chrome.hide();
        0
    } else {
        let height = (scale * CHROME_HEIGHT).round() as u32;
        let _ = chrome.set_size(tauri::PhysicalSize::new(size.width, height));
        let _ = chrome.show();
        let maximized = window.is_maximized().unwrap_or(false);
        let _ = chrome.eval(format!("window.setMaximized?.({maximized})"));
        height
    };
    if let Some(content) = app.get_webview("board") {
        let _ = content.set_bounds(tauri::Rect {
            position: tauri::PhysicalPosition::new(0, top as i32).into(),
            size: tauri::PhysicalSize::new(size.width, size.height.saturating_sub(top)).into(),
        });
    }
}

fn hide_settings(app: &tauri::AppHandle) {
    if SETTINGS_REQUESTED.load(Ordering::SeqCst) {
        return;
    }
    if let Some(main) = app.get_webview_window("main") {
        let _ = main.hide();
    }
}

fn show_settings(app: &tauri::AppHandle) {
    SETTINGS_REQUESTED.store(true, Ordering::SeqCst);
    let Some(main) = app.get_webview_window("main") else {
        return;
    };
    #[cfg(target_os = "linux")]
    {
        let header_window = main.clone();
        let _ = app.run_on_main_thread(move || {
            let _ = attach_header(&header_window, "配置", settings_tools());
        });
    }
    let _ = main.show();
    let _ = main.unminimize();
    let _ = main.set_focus();
}

fn set_board_fullscreen(app: &tauri::AppHandle, fullscreen: Option<bool>) {
    let Some(window) = app.get_window("board") else {
        return;
    };
    let next = fullscreen.unwrap_or_else(|| !window.is_fullscreen().unwrap_or(false));
    let _ = window.set_fullscreen(next);
    if let Some(view) = app.get_webview("board") {
        let _ = view.eval(format!("window.__boardFullscreen={next};"));
        if next {
            let _ = view.set_focus();
        }
    }
    layout_board(app);
}

fn query_value(query: &str, key: &str) -> String {
    for pair in query.split('&') {
        let mut parts = pair.splitn(2, '=');
        if parts.next() == Some(key) {
            return urlencoding_decode(parts.next().unwrap_or(""));
        }
    }
    String::new()
}

fn urlencoding_decode(raw: &str) -> String {
    let mut out = Vec::new();
    let bytes = raw.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let Ok(v) = u8::from_str_radix(
                std::str::from_utf8(&bytes[i + 1..i + 3]).unwrap_or("00"),
                16,
            ) {
                out.push(v);
                i += 3;
                continue;
            }
        }
        if bytes[i] == b'+' {
            out.push(b' ');
        } else {
            out.push(bytes[i]);
        }
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

fn dispatch_action(app: &tauri::AppHandle, path: &str, query: &str) {
    match path {
        "/settings" => show_settings(app),
        "/fullscreen" => set_board_fullscreen(app, None),
        "/exit-fullscreen" => set_board_fullscreen(app, Some(false)),
        "/minimize" => {
            if let Some(window) = app.get_window("board") {
                let _ = window.minimize();
            }
        }
        "/maximize" => {
            if let Some(window) = app.get_window("board") {
                if window.is_maximized().unwrap_or(false) {
                    let _ = window.unmaximize();
                } else {
                    let _ = window.maximize();
                }
            }
        }
        "/close" => app.exit(0),
        "/retry" => {
            let app = app.clone();
            std::thread::spawn(move || {
                let config = app.state::<DesktopState>().config();
                let _ = open_board_window(&app, &config);
            });
        }
        "/pin" => {
            let app_id = query_value(query, "appId");
            let page_id = query_value(query, "pageId");
            let app_name = query_value(query, "appName");
            if app_id.is_empty() || page_id.is_empty() {
                return;
            }
            let mut config = app.state::<DesktopState>().config();
            config.app_id = app_id;
            config.page_id = page_id;
            if !app_name.is_empty() {
                config.app_name = app_name;
            }
            let _ = app.state::<DesktopState>().set_config(config);
        }
        "/page-fault" => {
            let code = query_value(query, "code").parse::<u16>().unwrap_or(404);
            let page = query_value(query, "url");
            let fault = board::fault_for_status(code);
            if let Some(window) = app.get_webview("board") {
                let _ = show_fault(&window, &fault, &page);
            }
        }
        _ => {}
    }
}

fn intercept(app: &tauri::AppHandle, url: &tauri::Url) -> bool {
    if url.host_str() != Some("desktop.kanban.local") {
        return true;
    }
    let path = url.path().to_string();
    let query = url.query().unwrap_or("").to_string();
    let app = app.clone();
    std::thread::spawn(move || dispatch_action(&app, &path, &query));
    false
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct BoardNotice {
    ok: bool,
    title: String,
    detail: String,
}

impl BoardNotice {
    fn ok() -> Self {
        Self {
            ok: true,
            title: "已打开看板".into(),
            detail: String::new(),
        }
    }

    fn fail(fault: &BoardFault) -> Self {
        Self {
            ok: false,
            title: fault.title.clone(),
            detail: fault.detail.clone(),
        }
    }
}

#[cfg(target_os = "linux")]
fn icon_button(icon: &str, tip: &str) -> gtk::Button {
    use gtk::prelude::*;
    let button = gtk::Button::from_icon_name(Some(icon), gtk::IconSize::LargeToolbar);
    button.set_tooltip_text(Some(tip));
    button.set_relief(gtk::ReliefStyle::None);
    button
}

#[cfg(target_os = "linux")]
fn act_on(app: &tauri::AppHandle, label: &str, action: &str) {
    match action {
        "close" if label == "board" || app.get_window("board").is_none() => app.exit(0),
        "close" => {
            SETTINGS_REQUESTED.store(false, Ordering::SeqCst);
            if let Some(window) = app.get_webview_window(label) {
                let _ = window.hide();
            }
        }
        "maximize" => {
            if let Some(window) = app.get_window(label) {
                if window.is_maximized().unwrap_or(false) {
                    let _ = window.unmaximize();
                } else {
                    let _ = window.maximize();
                }
            }
        }
        "minimize" => {
            if let Some(window) = app.get_window(label) {
                let _ = window.minimize();
            }
        }
        "settings" => show_settings(app),
        "refresh" => {
            if let Some(window) = app.get_webview_window("board") {
                let _ = window.eval("location.reload()");
            }
        }
        "fullscreen" => set_board_fullscreen(app, None),
        _ => {}
    }
}

#[cfg(target_os = "linux")]
fn attach_header(window: &tauri::WebviewWindow, title: &str, tools: &[(&str, &str, &str)]) -> Result<(), String> {
    use gtk::prelude::*;
    let gtk_window = window.gtk_window().map_err(|err| err.to_string())?;
    if gtk_window.titlebar().is_some() {
        return Ok(());
    }
    let header = gtk::HeaderBar::builder()
        .title(title)
        .show_close_button(false)
        .build();
    let label = window.label().to_string();
    for (icon, tip, action) in tools {
        let button = icon_button(icon, tip);
        let controls = window.clone();
        let label = label.clone();
        let action = (*action).to_string();
        button.connect_clicked(move |_| act_on(controls.app_handle(), &label, &action));
        header.pack_end(&button);
    }
    gtk_window.set_titlebar(Some(&header));
    header.show_all();
    Ok(())
}

#[cfg(target_os = "linux")]
fn board_tools() -> &'static [(&'static str, &'static str, &'static str)] {
    &[
        ("window-close-symbolic", "关闭", "close"),
        ("window-maximize-symbolic", "最大化", "maximize"),
        ("window-minimize-symbolic", "最小化", "minimize"),
        ("preferences-system-symbolic", "配置", "settings"),
        ("view-refresh-symbolic", "刷新", "refresh"),
        ("view-fullscreen-symbolic", "全屏", "fullscreen"),
    ]
}

#[cfg(target_os = "linux")]
fn settings_tools() -> &'static [(&'static str, &'static str, &'static str)] {
    &[
        ("window-close-symbolic", "关闭", "close"),
        ("window-maximize-symbolic", "最大化", "maximize"),
        ("window-minimize-symbolic", "最小化", "minimize"),
    ]
}

#[cfg(not(target_os = "windows"))]
fn attach_header_when_ready(app: &tauri::AppHandle) {
    let open_header = {
        let app = app.clone();
        move || {
            if let Some(window) = app.get_webview_window("board") {
                #[cfg(target_os = "linux")]
                if let Err(err) = attach_header(&window, "柔性看板", board_tools()) {
                    eprintln!("标题栏: {err}");
                }
                let _ = window.show();
            }
        }
    };
    #[cfg(target_os = "linux")]
    if gtk::is_initialized_main_thread() {
        open_header();
        return;
    }
    let _ = app.run_on_main_thread(open_header);
}

#[cfg(target_os = "windows")]
fn create_board(
    app: &tauri::AppHandle,
    loading: tauri::Url,
    script: &str,
) -> Result<tauri::Webview, String> {
    let titlebar = tauri::WebviewUrl::App("titlebar.html".into());
    let window = tauri::WindowBuilder::new(app, "board")
        .title("柔性看板")
        .inner_size(1280.0, 800.0)
        .min_inner_size(420.0, 240.0)
        .maximized(true)
        .visible(false)
        .decorations(false)
        .build()
        .map_err(|err| err.to_string())?;

    // Keep the local controls separate from the remote board and its permissions.
    let children = (|| -> tauri::Result<_> {
        let controls = app.clone();
        let chrome = tauri::WebviewBuilder::new("chrome", titlebar)
            .focused(false)
            .on_page_load(|view, payload| {
                if payload.event() == tauri::webview::PageLoadEvent::Finished {
                    layout_board(view.app_handle());
                }
            })
            .on_navigation(move |url| {
                if url.host_str() == Some("desktop.kanban.local") {
                    let app = controls.clone();
                    match url.path() {
                        "/drag" => {
                            if let Some(window) = app.get_window("board") {
                                let _ = window.start_dragging();
                            }
                        }
                        "/refresh" => {
                            if let Some(board) = app.get_webview("board") {
                                let _ = board.reload();
                            }
                        }
                        _ => return intercept(&app, url),
                    }
                    return false;
                }
                url.path() == "/titlebar.html"
                    && matches!(url.host_str(), Some("tauri.localhost" | "localhost" | "127.0.0.1"))
            });
        let origin = tauri::LogicalPosition::new(0.0, 0.0);
        window.add_child(chrome, origin, tauri::LogicalSize::new(1280.0, CHROME_HEIGHT))?;
        let handle = app.clone();
        let board = tauri::WebviewBuilder::new("board", tauri::WebviewUrl::External(loading))
            .initialization_script(script)
            .on_navigation(move |url| intercept(&handle, url))
            .on_page_load(|view, payload| {
                if payload.event() == tauri::webview::PageLoadEvent::Finished {
                    let fullscreen = view.window().is_fullscreen().unwrap_or(false);
                    let _ = view.eval(format!("window.__boardFullscreen={fullscreen};"));
                }
            });
        window.add_child(board, origin, window.inner_size()?)
    })();
    let board = children.map_err(|err| {
        let _ = window.destroy();
        err.to_string()
    })?;
    layout_board(app);
    Ok(board)
}

#[cfg(not(target_os = "windows"))]
fn create_board(
    app: &tauri::AppHandle,
    loading: tauri::Url,
    script: &str,
) -> Result<tauri::Webview, String> {
    let app_handle = app.clone();
    let window = tauri::WebviewWindowBuilder::new(app, "board", tauri::WebviewUrl::External(loading))
        .title("柔性看板")
        .inner_size(1280.0, 800.0)
        .maximized(true)
        .visible(false)
        .decorations(true)
        .background_color(tauri::window::Color(230, 238, 242, 255))
        .initialization_script(script)
        .on_navigation({
            let app_handle = app_handle.clone();
            move |url| intercept(&app_handle, url)
        })
        .on_page_load(|webview, payload| {
            if payload.event() != tauri::webview::PageLoadEvent::Finished {
                return;
            }
            let fullscreen = webview.is_fullscreen().unwrap_or(false);
            let _ = webview.eval(format!("window.__boardFullscreen={fullscreen};"));
        })
        .build()
        .map_err(|err| err.to_string())?;
    attach_header_when_ready(app);
    Ok(window.as_ref().clone())
}

fn ensure_board_window(
    app: &tauri::AppHandle,
    config: &DesktopConfig,
    home: &str,
) -> Result<tauri::Webview, String> {
    if let Some(board) = app.get_webview("board") {
        let _ = board.window().show();
        let _ = board.window().unminimize();
        return Ok(board);
    }
    let board = create_board(app, board::loading_page(home)?, &board_script(config))?;
    let events = app.clone();
    board.window().on_window_event(move |event| match event {
        tauri::WindowEvent::CloseRequested { .. } => events.exit(0),
        #[cfg(target_os = "windows")]
        tauri::WindowEvent::Resized(_) | tauri::WindowEvent::ScaleFactorChanged { .. } => {
            layout_board(&events);
        }
        _ => {}
    });
    #[cfg(target_os = "windows")]
    board.window().show().map_err(|err| err.to_string())?;
    Ok(board)
}

fn show_fault(view: &tauri::Webview, fault: &BoardFault, home: &str) -> BoardNotice {
    if let Ok(page) = fault.page_url(home) {
        let _ = view.navigate(page);
    }
    let _ = view.window().set_title(&fault.title);
    let _ = view.set_focus();
    BoardNotice::fail(fault)
}

fn open_board_window(
    app: &tauri::AppHandle,
    config: &DesktopConfig,
) -> Result<BoardNotice, String> {
    let _guard = BOARD_LOCK.lock().map_err(|_| "看板窗口正忙".to_string())?;
    let home = config.home_url.trim().to_string();
    let view = ensure_board_window(app, config, &home)?;
    if let Ok(page) = board::loading_page(&home) {
        let _ = view.navigate(page);
    }
    let _ = view.window().set_title("柔性看板");
    let _ = view.set_focus();

    if home.is_empty() {
        return Ok(show_fault(&view, &BoardFault::empty(), &home));
    }
    let url: tauri::Url = match home.parse() {
        Ok(url) => url,
        Err(_) => return Ok(show_fault(&view, &BoardFault::invalid(), &home)),
    };
    if let Err(fault) = board::probe(&url) {
        return Ok(show_fault(&view, &fault, &home));
    }
    view.navigate(url).map_err(|err| err.to_string())?;
    let _ = view.window().set_title("柔性看板");
    let _ = view.set_focus();
    hide_settings(app);
    Ok(BoardNotice::ok())
}

#[tauri::command]
fn get_config(state: tauri::State<DesktopState>) -> DesktopConfig {
    state.config()
}

#[tauri::command]
fn save_config(state: tauri::State<DesktopState>, config: DesktopConfig) -> Result<(), String> {
    state.set_config(config)
}

#[tauri::command]
fn use_open_page(app: tauri::AppHandle) -> Result<(), String> {
    let window = app
        .get_webview("board")
        .ok_or("先打开看板，并进入要开机显示的那一页")?;
    window
        .eval(
            r#"(function(){var app={};try{app=JSON.parse(localStorage.getItem("selectAppInfo")||"{}")}catch(e){}var page=localStorage.getItem("kanban.pageId")||"";if(!app.id||!page)return;location.href="https://desktop.kanban.local/pin?appId="+encodeURIComponent(app.id)+"&pageId="+encodeURIComponent(page)+"&appName="+encodeURIComponent(app.name||"");})()"#,
        )
        .map_err(|err| err.to_string())
}

#[tauri::command]
async fn open_board(
    app: tauri::AppHandle,
    state: tauri::State<'_, DesktopState>,
) -> Result<BoardNotice, String> {
    // Creating a WebView2 window on the IPC thread can block its event loop.
    let config = state.config();
    tauri::async_runtime::spawn_blocking(move || open_board_window(&app, &config))
        .await
        .map_err(|error| error.to_string())?
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .manage(DesktopState::new())
        .invoke_handler(tauri::generate_handler![
            get_config,
            save_config,
            open_board,
            use_open_page
        ])
        .setup(|app| {
            if let Some(window) = app.get_webview_window("main") {
                let _ = window.hide();
                let _ = window.set_title("柔性看板工位端");
                let hidden = window.clone();
                window.on_window_event(move |event| match event {
                    tauri::WindowEvent::CloseRequested { api, .. } => {
                        // Closing the only visible window must end a manual session.
                        if hidden.app_handle().get_window("board").is_none() {
                            return;
                        }
                        api.prevent_close();
                        SETTINGS_REQUESTED.store(false, Ordering::SeqCst);
                        let _ = hidden.hide();
                    }
                    tauri::WindowEvent::Focused(true) => {
                        if !SETTINGS_REQUESTED.load(Ordering::SeqCst) {
                            let _ = hidden.hide();
                        }
                    }
                    _ => {}
                });
            }
            let config = app.state::<DesktopState>().config();
            if config.open_board {
                let app_handle = app.handle().clone();
                if let Err(err) = open_board_window(&app_handle, &config) {
                    eprintln!("打开看板: {err}");
                    show_settings(&app_handle);
                } else {
                    hide_settings(&app_handle);
                }
            } else {
                show_settings(app.handle());
            }
            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
