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

The maximum object size defaults to 64 MiB. Set `--max-object-bytes` or `S3BOX_MAX_OBJECT_BYTES` to a positive byte count. Both declared length and actual received bytes are checked. Oversized uploads return `EntityTooLarge` and leave an existing object unchanged. Requests without the protocol-required content length are rejected. Concurrent uploads default to 4 (`S3BOX_MAX_UPLOADS` / `--max-uploads`), with a 60-second body read deadline (`S3BOX_UPLOAD_TIMEOUT_SECONDS`). Connections default to 64 (`S3BOX_MAX_CONNECTIONS`), each with a maximum lifetime of 120 seconds (`S3BOX_CONNECTION_TIMEOUT_SECONDS`). All budgets must be positive. Saturated uploads return SlowDown; excess connections are closed. Large existing-object reads still use buffered memory and need deployment-level monitoring.
