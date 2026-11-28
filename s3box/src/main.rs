mod store;

use std::net::SocketAddr;
use std::path::PathBuf;
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::Semaphore;

use clap::Parser;
use hyper_util::rt::{TokioExecutor, TokioIo};
use hyper_util::server::conn::auto::Builder as ConnBuilder;
use hyper_util::service::TowerToHyperService;
use s3s::auth::SimpleAuth;
use s3s::service::S3ServiceBuilder;
use tokio::net::TcpListener;
use tracing::info;

use crate::store::FileStore;

#[derive(Parser, Debug)]
#[command(
    name = "s3box",
    about = "Lightweight S3-compatible object store on a local directory"
)]
struct Args {
    /// Listen address
    #[arg(long, default_value = "127.0.0.1:9000", env = "S3BOX_BIND")]
    bind: SocketAddr,

    /// Data directory (one subdirectory per bucket)
    #[arg(long, default_value = "./data", env = "S3BOX_DATA_DIR")]
    data_dir: PathBuf,

    #[arg(long, default_value = "s3box", env = "S3BOX_ACCESS_KEY")]
    access_key: String,

    #[arg(long, default_value = "s3boxsecret", env = "S3BOX_SECRET_KEY")]
    secret_key: String,

    /// Maximum object upload size in bytes (default 64 MiB).
    #[arg(long, default_value = "67108864", env = "S3BOX_MAX_OBJECT_BYTES")]
    max_object_bytes: usize,
    #[arg(long, default_value = "4", value_parser = clap::value_parser!(u32).range(1..), env = "S3BOX_MAX_UPLOADS")]
    max_uploads: u32,
    #[arg(long, default_value = "64", value_parser = clap::value_parser!(u32).range(1..), env = "S3BOX_MAX_CONNECTIONS")]
    max_connections: u32,
    #[arg(long, default_value = "60", value_parser = clap::value_parser!(u64).range(1..), env = "S3BOX_UPLOAD_TIMEOUT_SECONDS")]
    upload_timeout_seconds: u64,
    #[arg(long, default_value = "120", value_parser = clap::value_parser!(u64).range(1..), env = "S3BOX_CONNECTION_TIMEOUT_SECONDS")]
    connection_timeout_seconds: u64,
}

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::try_from_default_env()
                .unwrap_or_else(|_| tracing_subscriber::EnvFilter::new("info")),
        )
        .init();

    let args = Args::parse();
    args.validate_bind()?;
    if args.max_object_bytes == 0 {
        return Err("max-object-bytes must be positive".into());
    }
    std::fs::create_dir_all(&args.data_dir)?;

    let store = FileStore::new(&args.data_dir)
        .with_limit(args.max_object_bytes)
        .with_upload_budget(
            args.max_uploads as usize,
            Duration::from_secs(args.upload_timeout_seconds),
        );
    let mut builder = S3ServiceBuilder::new(store);
    builder.set_auth(SimpleAuth::from_single(
        args.access_key.clone(),
        args.secret_key.clone(),
    ));
    let service = builder.build();

    let listener = TcpListener::bind(args.bind).await?;
    info!(
        bind = %args.bind,
        data_dir = %args.data_dir.display(),
        "s3box listening (path-style S3; SigV4 + presign via s3s)"
    );

    let connections = Arc::new(Semaphore::new(args.max_connections as usize));
    let connection_timeout = Duration::from_secs(args.connection_timeout_seconds);
    loop {
        let (stream, peer) = listener.accept().await?;
        let Ok(permit) = connections.clone().try_acquire_owned() else {
            drop(stream);
            continue;
        };
        let service = service.clone();
        tokio::spawn(async move {
            let _permit = permit;
            let io = TokioIo::new(stream);
            let builder = ConnBuilder::new(TokioExecutor::new());
            let serving = builder.serve_connection(io, TowerToHyperService::new(service));
            match tokio::time::timeout(connection_timeout, serving).await {
                Ok(Err(err)) => tracing::debug!(%peer, %err, "connection closed"),
                Err(_) => tracing::debug!(%peer, "connection deadline exceeded"),
                Ok(Ok(())) => {}
            }
        });
    }
}

impl Args {
    fn validate_bind(&self) -> Result<(), &'static str> {
        if !self.bind.ip().is_loopback()
            && (self.secret_key == "s3boxsecret" || self.secret_key.is_empty())
        {
            return Err("non-loopback listeners require an explicit non-default secret key");
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn defaults_to_loopback() {
        let args = Args::try_parse_from(["s3box"]).unwrap();
        assert!(args.bind.ip().is_loopback());
        assert!(args.validate_bind().is_ok());
    }
    #[test]
    fn rejects_default_secret_on_network_listener() {
        let args = Args::try_parse_from(["s3box", "--bind", "0.0.0.0:9000"]).unwrap();
        assert!(args.validate_bind().is_err());
    }
    #[test]
    fn accepts_explicit_network_credentials() {
        let args = Args::try_parse_from([
            "s3box",
            "--bind",
            "0.0.0.0:9000",
            "--secret-key",
            "test-explicit-key",
        ])
        .unwrap();
        assert!(args.validate_bind().is_ok());
    }
    #[test]
    fn rejects_zero_resource_budgets() {
        for flag in [
            "--max-uploads",
            "--max-connections",
            "--upload-timeout-seconds",
            "--connection-timeout-seconds",
        ] {
            assert!(Args::try_parse_from(["s3box", flag, "0"]).is_err());
        }
    }
}
