use std::path::PathBuf;
#[path = "config_path.rs"]
mod config_path;
use std::sync::Mutex;

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct DesktopConfig {
    /// 看板地址。启动后在独立窗口打开。
    pub home_url: String,
    /// 登录后进入的应用。对应 Viewer `flexSpecificApp.selectAppInfo.id`。
    pub app_id: String,
    /// 登录后进入的页面。对应 `flexSpecificApp.selectPageId`。
    pub page_id: String,
    /// 配置页展示用的应用名。空着不影响进入页面。
    pub app_name: String,
    /// 为 true 且 home_url 非空时，进程启动就打开看板窗口。
    pub open_board: bool,
}

impl Default for DesktopConfig {
    fn default() -> Self {
        Self {
            home_url: "http://127.0.0.1/".into(),
            app_id: String::new(),
            page_id: String::new(),
            app_name: String::new(),
            open_board: true,
        }
    }
}

fn config_path() -> PathBuf {
    config_path::resolve(std::env::var("HOME").ok(), std::env::var("USERPROFILE").ok())
}

pub fn load_config() -> DesktopConfig {
    let path = config_path();
    let Ok(text) = std::fs::read_to_string(&path) else {
        return DesktopConfig::default();
    };
    serde_json::from_str(&text).unwrap_or_else(|_| DesktopConfig::default())
}

pub fn save_config_file(config: &DesktopConfig) -> Result<(), String> {
    let path = config_path();
    if let Some(dir) = path.parent() {
        std::fs::create_dir_all(dir).map_err(|e| e.to_string())?;
    }
    let text = serde_json::to_string_pretty(config).map_err(|e| e.to_string())?;
    std::fs::write(&path, text).map_err(|e| e.to_string())?;
    Ok(())
}

pub struct DesktopState {
    config: Mutex<DesktopConfig>,
}

impl DesktopState {
    pub fn new() -> Self {
        Self {
            config: Mutex::new(load_config()),
        }
    }

    pub fn config(&self) -> DesktopConfig {
        self.config.lock().expect("config lock").clone()
    }

    pub fn set_config(&self, config: DesktopConfig) -> Result<(), String> {
        let mut current = self.config.lock().map_err(|_| "config lock poisoned")?;
        save_config_file(&config)?;
        *current = config;
        Ok(())
    }
}
