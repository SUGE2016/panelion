#!/bin/sh
set -e
cd "$(dirname "$0")"
if [ ! -d .venv ]; then
  python3 -m venv .venv
  .venv/bin/pip install -i https://pypi.tuna.tsinghua.edu.cn/simple -r requirements.lock.txt
fi
# 正式构建时自增：IDP_INCREMENT_BUILD=1 ./run.sh
if [ "${IDP_INCREMENT_BUILD:-}" = "1" ]; then
  n=0
  if [ -f build_number ]; then
    n=$(tr -d '[:space:]' < build_number)
  fi
  echo $((${n:-0} + 1)) > build_number
fi
exec .venv/bin/uvicorn app:app --host 0.0.0.0 --port "${IDP_PORT:-8090}"
