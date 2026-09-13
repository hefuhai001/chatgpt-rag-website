#!/usr/bin/env bash
# 启动 Milvus 单机版（内置 etcd + 本地存储）
# 用法：在项目根目录执行  bash milvus/run.sh
set -e

# 先删掉同名旧容器（数据在 ./milvus/volumes 里，不会丢）
docker rm -f milvus-standalone 2>/dev/null || true

docker run -d --name milvus-standalone \
  --security-opt seccomp:unconfined \
  -e ETCD_USE_EMBED=true \
  -e ETCD_DATA_DIR=/var/lib/milvus/etcd \
  -e ETCD_CONFIG_PATH=/milvus/configs/embedEtcd.yaml \
  -e COMMON_STORAGETYPE=local \
  -e DEPLOY_MODE=STANDALONE \
  -p 19530:19530 -p 9091:9091 -p 2379:2379 \
  -v ./milvus/embedEtcd.yaml:/milvus/configs/embedEtcd.yaml \
  -v ./milvus/user.yaml:/milvus/configs/user.yaml \
  -v ./milvus/volumes/milvus:/var/lib/milvus \
  milvusdb/milvus:v2.5.4 \
  milvus run standalone

docker ps --filter name=milvus-standalone --format 'NAME={{.Names}}  STATUS={{.Status}}'
