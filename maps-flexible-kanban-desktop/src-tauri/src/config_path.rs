use std::path::PathBuf;

pub fn resolve(home: Option<String>, profile: Option<String>) -> PathBuf {
    let base = home
        .filter(|s| !s.trim().is_empty())
        .or_else(|| profile.filter(|s| !s.trim().is_empty()))
        .map(PathBuf::from)
        .unwrap_or_else(|| PathBuf::from("."));
    base.join(".kanban/desktop-config.json")
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn uses_home() {
        assert_eq!(
            resolve(Some("/home/test".into()), None),
            PathBuf::from("/home/test/.kanban/desktop-config.json")
        );
    }
    #[test]
    fn uses_windows_profile_when_home_missing() {
        assert_eq!(
            resolve(None, Some("C:/Users/test".into())),
            PathBuf::from("C:/Users/test/.kanban/desktop-config.json")
        );
    }
    #[test]
    fn ignores_empty_home() {
        assert_eq!(
            resolve(Some("".into()), Some("profile".into())),
            PathBuf::from("profile/.kanban/desktop-config.json")
        );
    }
}
