use std::io::{Read, Write};
use std::net::{TcpStream, ToSocketAddrs};
use std::time::Duration;

use serde::Serialize;
use tauri::Url;

const STATUS_HTML: &str = include_str!("../assets/status.html");

#[derive(Clone)]
pub struct BoardFault {
    pub tone: &'static str,
    pub code: String,
    pub title: String,
    pub detail: String,
}

#[derive(Serialize)]
struct PageData<'a> {
    mode: &'a str,
    tone: &'a str,
    code: &'a str,
    title: &'a str,
    detail: &'a str,
    url: &'a str,
}

impl BoardFault {
    fn new(tone: &'static str, code: &str, title: &str, detail: &str) -> Self {
        Self {
            tone,
            code: code.into(),
            title: title.into(),
            detail: detail.into(),
        }
    }

    pub fn empty() -> Self {
        Self::new(
            "invalid",
            "未配置",
            "还没有看板地址",
            "请先填写看板地址，再打开看板。",
        )
    }

    pub fn invalid() -> Self {
        Self::new(
            "invalid",
            "地址无效",
            "看板地址无法使用",
            "请填写完整地址，例如 http://127.0.0.1/ 。",
        )
    }

    pub fn page_url(&self, home: &str) -> Result<Url, String> {
        page_url(
            "error",
            self.tone,
            &self.code,
            &self.title,
            &self.detail,
            home,
        )
    }
}

pub fn loading_page(home: &str) -> Result<Url, String> {
    page_url(
        "loading",
        "loading",
        "",
        "正在打开看板",
        "正在连接看板服务，请稍候。",
        home,
    )
}

pub fn probe(url: &Url) -> Result<(), BoardFault> {
    if url.scheme() == "https" {
        return Ok(());
    }
    if url.scheme() != "http" {
        return Err(BoardFault::invalid());
    }
    let mut current = url.clone();
    for _ in 0..5 {
        let (status, location) = http_exchange(&current)?;
        if (200..300).contains(&status) {
            return Ok(());
        }
        if (300..400).contains(&status) {
            let Some(loc) = location else {
                return Ok(());
            };
            current = match current.join(&loc) {
                Ok(next) => next,
                Err(_) => return Ok(()),
            };
            if current.scheme() != "http" {
                return Ok(());
            }
            continue;
        }
        return Err(fault_for_status(status));
    }
    Err(BoardFault::new(
        "server",
        "跳转过多",
        "看板地址跳转次数过多",
        "打开过程中连续跳转，没有到达可显示的页面。请核对看板地址。",
    ))
}

pub(crate) fn fault_for_status(status: u16) -> BoardFault {
    let code = status.to_string();
    match status {
        404 | 410 => BoardFault::new(
            "missing",
            &code,
            "没有找到这个页面",
            &format!("看板服务已经连通，但这个地址没有对应页面（{code}）。请核对地址，或等页面发布后再打开。"),
        ),
        401 | 403 => BoardFault::new(
            "denied",
            &code,
            "没有权限打开看板",
            &format!("服务拒绝了这次访问（{code}）。请核对地址，或确认当前是否允许打开这个页面。"),
        ),
        408 => timeout_fault(),
        400..=499 => BoardFault::new(
            "missing",
            &code,
            "看板没有打开这个页面",
            &format!("请求没有被接受（{code}）。请核对看板地址后再试。"),
        ),
        _ => BoardFault::new(
            "server",
            &code,
            "看板服务出现问题",
            &format!("服务有响应，但内部出错了（{code}）。可以先重试；如果一直失败，需要检查看板上的服务。"),
        ),
    }
}

fn down_fault() -> BoardFault {
    BoardFault::new(
        "down",
        "无法连接",
        "暂时连不上看板",
        "工位端访问不到这个地址。请确认看板服务已启动，并且这台电脑能访问它。",
    )
}

fn timeout_fault() -> BoardFault {
    BoardFault::new(
        "timeout",
        "超时",
        "看板响应超时",
        "地址没有在时间内返回。可以重试，或检查看板服务是否还在运行。",
    )
}

fn dns_fault() -> BoardFault {
    BoardFault::new(
        "down",
        "无法解析",
        "找不到看板主机",
        "这个地址的主机名无法解析。请改成看板所在机器的地址。",
    )
}

fn http_exchange(url: &Url) -> Result<(u16, Option<String>), BoardFault> {
    let host = url.host_str().ok_or_else(BoardFault::invalid)?;
    let port = url.port_or_known_default().unwrap_or(80);
    let endpoint = if host.contains(':') {
        format!("[{host}]:{port}")
    } else {
        format!("{host}:{port}")
    };
    let mut addrs = endpoint.to_socket_addrs().map_err(|_| dns_fault())?;
    let sock = addrs.next().ok_or_else(dns_fault)?;
    let mut stream = TcpStream::connect_timeout(&sock, Duration::from_secs(4)).map_err(|err| {
        if err.kind() == std::io::ErrorKind::TimedOut {
            timeout_fault()
        } else {
            down_fault()
        }
    })?;
    stream
        .set_read_timeout(Some(Duration::from_secs(4)))
        .map_err(|_| down_fault())?;
    stream
        .set_write_timeout(Some(Duration::from_secs(4)))
        .map_err(|_| down_fault())?;

    let mut path = if url.path().is_empty() {
        "/".to_string()
    } else {
        url.path().to_string()
    };
    if let Some(query) = url.query() {
        path.push('?');
        path.push_str(query);
    }
    let request = format!(
        "GET {path} HTTP/1.1\r\nHost: {}\r\nConnection: close\r\nAccept: text/html\r\nUser-Agent: kanban-desktop\r\n\r\n",
        url.authority()
    );
    stream
        .write_all(request.as_bytes())
        .map_err(|_| down_fault())?;

    let mut buf = Vec::new();
    let mut tmp = [0u8; 1024];
    while buf.len() < 8192 {
        match stream.read(&mut tmp) {
            Ok(0) => break,
            Ok(n) => {
                buf.extend_from_slice(&tmp[..n]);
                if buf.windows(4).any(|w| w == b"\r\n\r\n") {
                    break;
                }
            }
            Err(err)
                if err.kind() == std::io::ErrorKind::TimedOut
                    || err.kind() == std::io::ErrorKind::WouldBlock =>
            {
                if buf.is_empty() {
                    return Err(timeout_fault());
                }
                break;
            }
            Err(_) => return Err(down_fault()),
        }
    }
    parse_status(&buf).ok_or_else(|| {
        BoardFault::new(
            "server",
            "无响应",
            "看板没有返回页面",
            "地址有连接，但没有返回可识别的页面。可以重试，或检查看板服务。",
        )
    })
}

fn parse_status(buf: &[u8]) -> Option<(u16, Option<String>)> {
    let text = std::str::from_utf8(buf).ok()?;
    let header_block = text.split("\r\n\r\n").next().unwrap_or(text);
    let mut lines = header_block.lines();
    let status: u16 = lines.next()?.split_whitespace().nth(1)?.parse().ok()?;
    let location = lines.find_map(|line| {
        let (name, value) = line.split_once(':')?;
        if name.eq_ignore_ascii_case("location") {
            Some(value.trim().to_string())
        } else {
            None
        }
    });
    Some((status, location))
}

fn page_url(
    mode: &str,
    tone: &str,
    code: &str,
    title: &str,
    detail: &str,
    home: &str,
) -> Result<Url, String> {
    let json = serde_json::to_string(&PageData {
        mode,
        tone,
        code,
        title,
        detail,
        url: home,
    })
    .map_err(|err| err.to_string())?
    .replace('<', "\\u003c");
    let html = STATUS_HTML.replace("__PAYLOAD__", &json);
    data_url(&html)
}

pub(crate) fn data_url(html: &str) -> Result<Url, String> {
    let mut encoded = String::from("data:text/html;charset=utf-8,");
    for byte in html.bytes() {
        match byte {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                encoded.push(byte as char);
            }
            _ => encoded.push_str(&format!("%{byte:02X}")),
        }
    }
    Url::parse(&encoded).map_err(|err| err.to_string())
}
