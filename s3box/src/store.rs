use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use std::time::Duration;
use std::time::SystemTime;
use tokio::sync::Semaphore;
static NEXT_UPLOAD: AtomicU64 = AtomicU64::new(0);
const TEMP_PREFIX: &str = ".s3box-tmp-";

use async_trait::async_trait;
use bytes::{Bytes, BytesMut};
use futures::TryStreamExt;
use md5::{Digest, Md5};
use s3s::dto::*;
use s3s::{s3_error, S3Request, S3Response, S3Result, S3};
use tokio::fs;
use tokio::io::{AsyncReadExt, AsyncSeekExt, AsyncWriteExt};

const READ_CHUNK: usize = 64 * 1024;
const MAX_READERS: usize = 64;

// One handle pins the object across concurrent atomic replacements. The permit
// belongs to the response body so disconnecting releases the budget as well.
struct ObjectReader {
    file: fs::File,
    meta: std::fs::Metadata,
    _permit: tokio::sync::OwnedSemaphorePermit,
}

impl ObjectReader {
    async fn etag(&mut self) -> S3Result<ETag> {
        let mut hash = Md5::new();
        let mut buf = vec![0; READ_CHUNK];
        let mut left = self.meta.len();
        while left > 0 {
            let n = left.min(READ_CHUNK as u64) as usize;
            self.file
                .read_exact(&mut buf[..n])
                .await
                .map_err(|_| s3_error!(InternalError, "cannot read object"))?;
            hash.update(&buf[..n]);
            left -= n as u64;
        }
        Ok(ETag::Strong(format!("{:x}", hash.finalize())))
    }

    fn stream(self, length: u64) -> StreamingBlob {
        StreamingBlob::wrap(futures::stream::try_unfold(
            (self, length),
            |(mut reader, left)| async move {
                if left == 0 {
                    return Ok::<_, std::io::Error>(None);
                }
                let n = left.min(READ_CHUNK as u64) as usize;
                let mut chunk = vec![0; n];
                reader.file.read_exact(&mut chunk).await?;
                Ok(Some((Bytes::from(chunk), (reader, left - n as u64))))
            },
        ))
    }
}

#[derive(Clone)]
pub struct FileStore {
    root: PathBuf,
    max_object_bytes: usize,
    upload_slots: Arc<Semaphore>,
    read_slots: Arc<Semaphore>,
    upload_timeout: Duration,
}

impl FileStore {
    pub fn new(root: impl Into<PathBuf>) -> Self {
        Self {
            root: root.into(),
            max_object_bytes: 64 * 1024 * 1024,
            upload_slots: Arc::new(Semaphore::new(4)),
            read_slots: Arc::new(Semaphore::new(MAX_READERS)),
            upload_timeout: Duration::from_secs(60),
        }
    }

    pub fn with_limit(mut self, limit: usize) -> Self {
        self.max_object_bytes = limit;
        self
    }

    pub fn with_upload_budget(mut self, concurrency: usize, timeout: Duration) -> Self {
        self.upload_slots = Arc::new(Semaphore::new(concurrency));
        self.upload_timeout = timeout;
        self
    }

    async fn open_object(&self, bucket: &str, key: &str) -> S3Result<ObjectReader> {
        let permit = self
            .read_slots
            .clone()
            .try_acquire_owned()
            .map_err(|_| s3_error!(SlowDown, "concurrent read limit reached"))?;
        let path = self.object_path(bucket, key)?;
        if !self.bucket_dir(bucket)?.is_dir() {
            return Err(s3_error!(NoSuchBucket, "bucket does not exist"));
        }
        let file = fs::File::open(path).await.map_err(|err| match err.kind() {
            std::io::ErrorKind::NotFound | std::io::ErrorKind::NotADirectory => {
                s3_error!(NoSuchKey, "object not found")
            }
            _ => s3_error!(InternalError, "cannot open object"),
        })?;
        let meta = file
            .metadata()
            .await
            .map_err(|_| s3_error!(InternalError, "cannot stat object"))?;
        if !meta.is_file() {
            return Err(s3_error!(NoSuchKey, "object not found"));
        }
        Ok(ObjectReader {
            file,
            meta,
            _permit: permit,
        })
    }

    fn bucket_dir(&self, bucket: &str) -> S3Result<PathBuf> {
        validate_name(bucket)?;
        let path = self.root.join(bucket);
        reject_symlinks(&self.root, &path)?;
        Ok(path)
    }

    fn object_path(&self, bucket: &str, key: &str) -> S3Result<PathBuf> {
        if key.is_empty() || key.contains('\\') || key.contains(':') {
            return Err(s3_error!(InvalidArgument, "invalid object key"));
        }
        let dir = self.bucket_dir(bucket)?;
        let mut path = dir;
        for part in key.split('/') {
            if part.is_empty() {
                continue;
            }
            if part == "." || part == ".." || part.contains('\0') || part.starts_with(TEMP_PREFIX) {
                return Err(s3_error!(InvalidArgument, "invalid object key"));
            }
            path.push(part);
        }
        if !path.starts_with(&self.root) {
            return Err(s3_error!(InvalidArgument, "invalid object key"));
        }
        reject_symlinks(&self.root, &path)?;
        Ok(path)
    }
}

fn reject_symlinks(root: &Path, target: &Path) -> S3Result<()> {
    let mut current = root.to_path_buf();
    let relative = target
        .strip_prefix(root)
        .map_err(|_| s3_error!(InvalidArgument, "invalid path"))?;
    for part in relative.components() {
        current.push(part);
        match std::fs::symlink_metadata(&current) {
            Ok(meta) if meta.file_type().is_symlink() => {
                return Err(s3_error!(InvalidArgument, "symlinks are not supported"))
            }
            Ok(_) => {}
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => break,
            Err(_) => return Err(s3_error!(InternalError, "cannot inspect object path")),
        }
    }
    Ok(())
}

fn validate_name(name: &str) -> S3Result<()> {
    if name.is_empty()
        || name.contains('/')
        || name.contains('\\')
        || name.contains(':')
        || name.contains('\0')
        || name == "."
        || name == ".."
    {
        return Err(s3_error!(InvalidBucketName, "invalid bucket name"));
    }
    Ok(())
}

fn etag_of(bytes: &[u8]) -> ETag {
    ETag::Strong(format!("{:x}", Md5::digest(bytes)))
}

fn ts(time: SystemTime) -> Timestamp {
    Timestamp::from(time)
}

async fn collect_body(mut body: StreamingBlob, limit: usize) -> S3Result<Bytes> {
    let mut bytes = BytesMut::new();
    while let Some(chunk) = body
        .try_next()
        .await
        .map_err(|_| s3_error!(InternalError, "failed to read body"))?
    {
        if chunk.len() > limit.saturating_sub(bytes.len()) {
            return Err(s3_error!(
                EntityTooLarge,
                "object exceeds configured upload limit"
            ));
        }
        bytes.extend_from_slice(&chunk);
    }
    Ok(bytes.freeze())
}

#[async_trait]
impl S3 for FileStore {
    async fn list_buckets(
        &self,
        _req: S3Request<ListBucketsInput>,
    ) -> S3Result<S3Response<ListBucketsOutput>> {
        let mut buckets = Vec::new();
        let mut entries = fs::read_dir(&self.root)
            .await
            .map_err(|_| s3_error!(InternalError, "cannot read data dir"))?;
        while let Some(entry) = entries
            .next_entry()
            .await
            .map_err(|_| s3_error!(InternalError, "cannot read data dir"))?
        {
            let meta = entry
                .metadata()
                .await
                .map_err(|_| s3_error!(InternalError, "cannot stat"))?;
            if meta.is_dir() {
                buckets.push(Bucket {
                    name: Some(entry.file_name().to_string_lossy().into_owned()),
                    creation_date: meta.created().ok().or_else(|| meta.modified().ok()).map(ts),
                    ..Default::default()
                });
            }
        }
        Ok(S3Response::new(ListBucketsOutput {
            buckets: Some(buckets),
            ..Default::default()
        }))
    }

    async fn create_bucket(
        &self,
        req: S3Request<CreateBucketInput>,
    ) -> S3Result<S3Response<CreateBucketOutput>> {
        let dir = self.bucket_dir(&req.input.bucket)?;
        if dir.exists() {
            return Err(s3_error!(BucketAlreadyOwnedByYou, "bucket exists"));
        }
        fs::create_dir_all(&dir)
            .await
            .map_err(|_| s3_error!(InternalError, "cannot create bucket"))?;
        Ok(S3Response::new(CreateBucketOutput {
            location: Some(format!("/{}", req.input.bucket)),
        }))
    }

    async fn head_bucket(
        &self,
        req: S3Request<HeadBucketInput>,
    ) -> S3Result<S3Response<HeadBucketOutput>> {
        let dir = self.bucket_dir(&req.input.bucket)?;
        if !dir.is_dir() {
            return Err(s3_error!(NoSuchBucket, "bucket does not exist"));
        }
        Ok(S3Response::new(HeadBucketOutput::default()))
    }

    async fn get_bucket_location(
        &self,
        req: S3Request<GetBucketLocationInput>,
    ) -> S3Result<S3Response<GetBucketLocationOutput>> {
        let dir = self.bucket_dir(&req.input.bucket)?;
        if !dir.is_dir() {
            return Err(s3_error!(NoSuchBucket, "bucket does not exist"));
        }
        Ok(S3Response::new(GetBucketLocationOutput {
            location_constraint: None,
        }))
    }

    async fn put_object(
        &self,
        req: S3Request<PutObjectInput>,
    ) -> S3Result<S3Response<PutObjectOutput>> {
        let _permit = self
            .upload_slots
            .try_acquire()
            .map_err(|_| s3_error!(SlowDown, "concurrent upload limit reached"))?;
        let input = req.input;
        if input
            .content_length
            .is_some_and(|length| length < 0 || length as u64 > self.max_object_bytes as u64)
        {
            return Err(s3_error!(
                EntityTooLarge,
                "object exceeds configured upload limit"
            ));
        }
        let path = self.object_path(&input.bucket, &input.key)?;
        if !self.bucket_dir(&input.bucket)?.is_dir() {
            return Err(s3_error!(NoSuchBucket, "bucket does not exist"));
        }
        if let Some(parent) = path.parent() {
            fs::create_dir_all(parent)
                .await
                .map_err(|_| s3_error!(InternalError, "cannot create prefix"))?;
        }
        let body = match input.body {
            Some(blob) => tokio::time::timeout(
                self.upload_timeout,
                collect_body(blob, self.max_object_bytes),
            )
            .await
            .map_err(|_| s3_error!(RequestTimeout, "upload deadline exceeded"))??,
            None => Bytes::new(),
        };
        let id = NEXT_UPLOAD.fetch_add(1, Ordering::Relaxed);
        let tmp = path.with_file_name(format!("{TEMP_PREFIX}{}-{id}", std::process::id()));
        let mut file = fs::OpenOptions::new()
            .write(true)
            .create_new(true)
            .open(&tmp)
            .await
            .map_err(|_| s3_error!(InternalError, "cannot create upload file"))?;
        let write_tmp = async {
            file.write_all(&body).await?;
            file.sync_all().await?;
            drop(file);
            fs::rename(&tmp, &path).await?;
            Ok::<(), std::io::Error>(())
        };
        if let Err(_err) = write_tmp.await {
            let _ = std::fs::remove_file(&tmp);
            return Err(s3_error!(InternalError, "cannot write object"));
        }
        Ok(S3Response::new(PutObjectOutput {
            e_tag: Some(etag_of(&body)),
            ..Default::default()
        }))
    }

    async fn get_object(
        &self,
        req: S3Request<GetObjectInput>,
    ) -> S3Result<S3Response<GetObjectOutput>> {
        let mut reader = self.open_object(&req.input.bucket, &req.input.key).await?;
        let size = reader.meta.len();
        let (start, length, content_range) = match req.input.range {
            Some(range) => {
                let span = range.check(size)?;
                if span.is_empty() {
                    return Err(s3_error!(InvalidRange));
                }
                (
                    span.start,
                    span.end - span.start,
                    Some(format!("bytes {}-{}/{size}", span.start, span.end - 1)),
                )
            }
            None => (0, size, None),
        };
        let etag = reader.etag().await?;
        reader
            .file
            .seek(std::io::SeekFrom::Start(start))
            .await
            .map_err(|_| s3_error!(InternalError, "cannot seek object"))?;
        Ok(S3Response::new(GetObjectOutput {
            accept_ranges: Some("bytes".into()),
            content_range,
            content_length: Some(i64::try_from(length).unwrap_or(i64::MAX)),
            e_tag: Some(etag),
            last_modified: reader.meta.modified().ok().map(ts),
            body: Some(reader.stream(length)),
            ..Default::default()
        }))
    }

    async fn head_object(
        &self,
        req: S3Request<HeadObjectInput>,
    ) -> S3Result<S3Response<HeadObjectOutput>> {
        let mut reader = self.open_object(&req.input.bucket, &req.input.key).await?;
        Ok(S3Response::new(HeadObjectOutput {
            content_length: Some(i64::try_from(reader.meta.len()).unwrap_or(i64::MAX)),
            e_tag: Some(reader.etag().await?),
            last_modified: reader.meta.modified().ok().map(ts),
            ..Default::default()
        }))
    }

    async fn delete_object(
        &self,
        req: S3Request<DeleteObjectInput>,
    ) -> S3Result<S3Response<DeleteObjectOutput>> {
        let path = self.object_path(&req.input.bucket, &req.input.key)?;
        match fs::remove_file(&path).await {
            Ok(()) => {}
            Err(err) if err.kind() == std::io::ErrorKind::NotFound => {}
            Err(_) => return Err(s3_error!(InternalError, "cannot delete object")),
        }
        Ok(S3Response::new(DeleteObjectOutput::default()))
    }

    async fn list_objects(
        &self,
        req: S3Request<ListObjectsInput>,
    ) -> S3Result<S3Response<ListObjectsOutput>> {
        let listed = self
            .list_prefix(
                &req.input.bucket,
                req.input.prefix.as_deref(),
                req.input.max_keys,
            )
            .await?;
        Ok(S3Response::new(ListObjectsOutput {
            name: Some(req.input.bucket),
            prefix: req.input.prefix,
            max_keys: Some(listed.max_keys),
            is_truncated: Some(listed.truncated),
            contents: Some(listed.contents),
            ..Default::default()
        }))
    }

    async fn list_objects_v2(
        &self,
        req: S3Request<ListObjectsV2Input>,
    ) -> S3Result<S3Response<ListObjectsV2Output>> {
        let listed = self
            .list_prefix(
                &req.input.bucket,
                req.input.prefix.as_deref(),
                req.input.max_keys,
            )
            .await?;
        Ok(S3Response::new(ListObjectsV2Output {
            name: Some(req.input.bucket),
            prefix: req.input.prefix,
            max_keys: Some(listed.max_keys),
            key_count: Some(listed.contents.len() as i32),
            is_truncated: Some(listed.truncated),
            contents: Some(listed.contents),
            ..Default::default()
        }))
    }
}

struct Listed {
    contents: Vec<Object>,
    truncated: bool,
    max_keys: i32,
}

impl FileStore {
    async fn list_prefix(
        &self,
        bucket: &str,
        prefix: Option<&str>,
        max_keys: Option<i32>,
    ) -> S3Result<Listed> {
        let dir = self.bucket_dir(bucket)?;
        if !dir.is_dir() {
            return Err(s3_error!(NoSuchBucket, "bucket does not exist"));
        }
        let prefix = prefix.unwrap_or("");
        let max_keys = max_keys.unwrap_or(1000).clamp(1, 1000) as usize;
        let mut keys = Vec::new();
        collect_keys(&dir, Path::new(""), &mut keys)
            .await
            .map_err(|_| s3_error!(InternalError, "cannot list objects"))?;
        keys.retain(|k| k.starts_with(prefix));
        keys.sort();
        let truncated = keys.len() > max_keys;
        keys.truncate(max_keys);

        let mut contents = Vec::with_capacity(keys.len());
        for key in &keys {
            let path = self.object_path(bucket, key)?;
            let meta = fs::metadata(&path)
                .await
                .map_err(|_| s3_error!(InternalError, "cannot stat object"))?;
            contents.push(Object {
                key: Some(key.clone()),
                size: Some(i64::try_from(meta.len()).unwrap_or(i64::MAX)),
                last_modified: meta.modified().ok().map(ts),
                ..Default::default()
            });
        }
        Ok(Listed {
            contents,
            truncated,
            max_keys: max_keys as i32,
        })
    }
}

async fn collect_keys(dir: &Path, rel: &Path, out: &mut Vec<String>) -> std::io::Result<()> {
    let mut entries = fs::read_dir(dir).await?;
    while let Some(entry) = entries.next_entry().await? {
        let name = entry.file_name();
        let next_rel = rel.join(&name);
        if name.to_string_lossy().starts_with(TEMP_PREFIX) {
            continue;
        }
        let meta = fs::symlink_metadata(entry.path()).await?;
        if meta.file_type().is_symlink() {
            continue;
        }
        if meta.is_dir() {
            Box::pin(collect_keys(&entry.path(), &next_rel, out)).await?;
        } else {
            out.push(next_rel.to_string_lossy().replace('\\', "/"));
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    struct Fixture(PathBuf);
    impl Fixture {
        fn new() -> Self {
            let path = std::env::temp_dir().join(format!(
                "s3box-test-{}-{}",
                std::process::id(),
                NEXT_UPLOAD.fetch_add(1, Ordering::Relaxed)
            ));
            std::fs::create_dir_all(path.join("bucket")).unwrap();
            Self(path)
        }
    }
    impl Drop for Fixture {
        fn drop(&mut self) {
            let _ = std::fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn rejects_platform_specific_path_escapes() {
        let root = Fixture::new();
        let store = FileStore::new(&root.0);
        for key in [
            "../escape",
            "a/../b",
            "a\\b",
            "C:escape",
            "",
            ".s3box-tmp-hidden",
        ] {
            assert!(store.object_path("bucket", key).is_err(), "{key}");
        }
        for bucket in ["../escape", "C:escape", "a\\b"] {
            assert!(store.bucket_dir(bucket).is_err());
        }
        assert!(store.object_path("bucket", "script/widget.js").is_ok());
    }

    #[cfg(unix)]
    #[tokio::test]
    async fn rejects_symlinks_and_excludes_temporary_objects() {
        let root = Fixture::new();
        let store = FileStore::new(&root.0);
        std::os::unix::fs::symlink(std::env::temp_dir(), root.0.join("bucket/link")).unwrap();
        assert!(store.object_path("bucket", "link/secret").is_err());
        std::fs::write(root.0.join("bucket/.s3box-tmp-orphan"), b"private").unwrap();
        std::fs::write(root.0.join("bucket/visible"), b"public").unwrap();
        let listed = store.list_prefix("bucket", None, None).await.unwrap();
        assert_eq!(listed.contents.len(), 1);
        assert_eq!(listed.contents[0].key.as_deref(), Some("visible"));
    }

    #[tokio::test]
    async fn streaming_read_pins_version_and_releases_slot_on_disconnect() {
        let root = Fixture::new();
        let mut store = FileStore::new(&root.0);
        store.read_slots = Arc::new(Semaphore::new(1));
        let original = vec![7; READ_CHUNK * 3 + 1];
        put(&store, "bucket", original.clone()).await.unwrap();
        let mut reader = store.open_object("bucket", "same-key").await.unwrap();
        assert_eq!(reader.etag().await.unwrap(), etag_of(&original));
        reader.file.rewind().await.unwrap();
        let mut body = reader.stream(original.len() as u64);
        assert_eq!(body.try_next().await.unwrap().unwrap().len(), READ_CHUNK);
        assert!(store.open_object("bucket", "same-key").await.is_err());
        put(&store, "bucket", vec![1; 3]).await.unwrap();
        assert_eq!(
            body.try_next().await.unwrap().unwrap(),
            &original[..READ_CHUNK]
        );
        drop(body);
        let mut next = store.open_object("bucket", "same-key").await.unwrap();
        assert_eq!(next.etag().await.unwrap(), etag_of(&[1; 3]));
    }

    async fn put(
        store: &FileStore,
        bucket: &str,
        bytes: Vec<u8>,
    ) -> S3Result<S3Response<PutObjectOutput>> {
        let input = PutObjectInput::builder()
            .bucket(bucket.into())
            .key("same-key".into())
            .body(Some(StreamingBlob::from_bytes(Bytes::from(bytes))))
            .build()
            .unwrap();
        store
            .put_object(S3Request {
                input,
                method: Default::default(),
                uri: Default::default(),
                headers: Default::default(),
                extensions: Default::default(),
                credentials: None,
                region: None,
                service: None,
                trailing_headers: None,
            })
            .await
    }

    #[tokio::test]
    async fn concurrent_writes_leave_one_complete_object() {
        let root = Fixture::new();
        let store = FileStore::new(&root.0);
        let (a, b) = tokio::join!(
            put(&store, "bucket", vec![1; 10000]),
            put(&store, "bucket", vec![2; 20000])
        );
        a.unwrap();
        b.unwrap();
        let bytes = std::fs::read(root.0.join("bucket/same-key")).unwrap();
        assert!(bytes == vec![1; 10000] || bytes == vec![2; 20000]);
        assert_eq!(std::fs::read_dir(root.0.join("bucket")).unwrap().count(), 1);
    }

    #[tokio::test]
    async fn put_requires_an_existing_bucket() {
        let root = Fixture::new();
        let store = FileStore::new(&root.0);
        assert!(put(&store, "missing", vec![1]).await.is_err());
        assert!(!root.0.join("missing").exists());
    }
    #[tokio::test]
    async fn upload_accepts_exact_limit_and_rejects_one_byte_over() {
        assert_eq!(
            collect_body(StreamingBlob::from_bytes(Bytes::from_static(b"1234")), 4)
                .await
                .unwrap()
                .len(),
            4
        );
        assert!(
            collect_body(StreamingBlob::from_bytes(Bytes::from_static(b"12345")), 4)
                .await
                .is_err()
        );
    }
    #[tokio::test]
    async fn oversized_upload_preserves_existing_object_and_leaves_no_temp_file() {
        let root = Fixture::new();
        let store = FileStore::new(&root.0).with_limit(4);
        put(&store, "bucket", vec![1; 4]).await.unwrap();
        assert!(put(&store, "bucket", vec![2; 5]).await.is_err());
        assert_eq!(
            std::fs::read(root.0.join("bucket/same-key")).unwrap(),
            vec![1; 4]
        );
        assert_eq!(std::fs::read_dir(root.0.join("bucket")).unwrap().count(), 1);
    }
    #[tokio::test]
    async fn counts_all_chunks_without_declared_length() {
        let chunks = vec![
            Ok::<_, std::io::Error>(Bytes::from_static(b"123")),
            Ok(Bytes::from_static(b"45")),
        ];
        let body = StreamingBlob::wrap(futures::stream::iter(chunks));
        assert!(collect_body(body, 4).await.is_err());
    }
    #[tokio::test]
    async fn saturated_upload_budget_rejects_and_recovers() {
        let root = Fixture::new();
        let store = FileStore::new(&root.0).with_upload_budget(1, Duration::from_secs(1));
        let permit = store.upload_slots.acquire().await.unwrap();
        assert!(put(&store, "bucket", vec![1]).await.is_err());
        assert!(!root.0.join("bucket/same-key").exists());
        drop(permit);
        assert!(put(&store, "bucket", vec![1]).await.is_ok());
    }
    #[tokio::test]
    async fn stalled_upload_times_out_and_releases_slot() {
        let root = Fixture::new();
        let store = FileStore::new(&root.0).with_upload_budget(1, Duration::from_millis(20));
        let input = PutObjectInput::builder()
            .bucket("bucket".into())
            .key("stalled".into())
            .body(Some(StreamingBlob::wrap(futures::stream::pending::<
                Result<Bytes, std::io::Error>,
            >())))
            .build()
            .unwrap();
        let request = S3Request {
            input,
            method: Default::default(),
            uri: Default::default(),
            headers: Default::default(),
            extensions: Default::default(),
            credentials: None,
            region: None,
            service: None,
            trailing_headers: None,
        };
        assert!(store.put_object(request).await.is_err());
        assert!(!root.0.join("bucket/stalled").exists());
        assert!(put(&store, "bucket", vec![1]).await.is_ok());
    }
}
