# s3box

Lightweight **S3-compatible** object store backed by a local directory. Not tied to any product (kanban, MAPS, etc.).

Protocol (SigV4 / XML / presigned URLs) is handled by [s3s](https://github.com/s3s-project/s3s). This crate implements a filesystem backend.

**First cut:** `GetObject` `PutObject` `HeadObject` `ListObjects`/`ListObjectsV2` `CreateBucket` `HeadBucket` `GetBucketLocation` `ListBuckets` `DeleteObject`. Presign is the standard AWS SigV4 query style — use any S3 SDK.

## Run

```bash
s3box --bind 127.0.0.1:9000 --data-dir ./data \
  --access-key s3box --secret-key s3boxsecret
```

Path-style endpoint: `http://127.0.0.1:9000`.

## License

Apache-2.0

默认监听 `127.0.0.1:9000`。对外监听须显式指定 `--bind` 和非默认 `--secret-key`（或对应环境变量）。数据目录应由服务账户独占管理，不支持桶或对象路径中的符号链接。`.s3box-tmp-` 为内部上传文件前缀，不允许用作对象路径分段。

## Upload limits

The maximum object size defaults to 64 MiB. Set `--max-object-bytes` or `S3BOX_MAX_OBJECT_BYTES` to a positive byte count. Both declared length and actual received bytes are checked. Oversized uploads return `EntityTooLarge` and leave an existing object unchanged. Requests without the protocol-required content length are rejected. Concurrent uploads default to 4 (`S3BOX_MAX_UPLOADS` / `--max-uploads`), with a 60-second body read deadline (`S3BOX_UPLOAD_TIMEOUT_SECONDS`). Connections default to 64 (`S3BOX_MAX_CONNECTIONS`), each with a maximum lifetime of 120 seconds (`S3BOX_CONNECTION_TIMEOUT_SECONDS`). All budgets must be positive. Saturated uploads return SlowDown; excess connections are closed.

## Downloads and tested operations

GET and HEAD share up to 64 active readers. Excess requests return SlowDown. Each reader hashes the open file in 64 KiB blocks to preserve the existing ETag. GET then seeks on the same handle and streams the requested bytes on demand. A full GET reads the file twice, including one scan before the first byte. HEAD and range requests also scan the file once for the ETag. Dropping a response releases its read slot. Upload size limits do not restrict existing objects.

| Operations | Coverage in the signed HTTP tests |
| --- | --- |
| ListBuckets, CreateBucket, HeadBucket, GetBucketLocation | Creation, visibility, location and missing bucket |
| PutObject | Exact limit, rejected uploads and connection limits |
| GetObject, HeadObject | Full and empty objects, existing objects over the upload limit, ETag, length, missing keys |
| GetObject with one byte range | Closed, open-ended, suffix, truncated end and unsatisfiable intervals |
| ListObjects, ListObjectsV2 | Prefix, ordering, max-keys and truncation flag |
| DeleteObject | Repeated delete and subsequent missing key |

Run `cargo test --locked` for interruption, replacement and upload regressions. Run `cargo build --release --locked` followed by `python ../scripts/test_upload_limits.py` for HTTP coverage. Multipart uploads, versioning and continuation tokens are outside this subset.
