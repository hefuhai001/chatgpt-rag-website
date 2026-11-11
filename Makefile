# 一键操作入口（Linux / macOS / WSL 可用；Windows 原生请在 README 里查等价命令）
# 所有命令都只读根目录的 .env，改配置只需改这一个文件。
.DEFAULT_GOAL := help

.PHONY: help dev up down build build-backend build-frontend logs ps

help: ## 显示可用命令
	@echo "用法: make <目标>"
	@grep -E '^[a-zA-Z_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  \033[36m%-16s\033[0m %s\n", $$1, $$2}'

dev: ## 开发：只起基础设施（Milvus），前后端在本地跑
	docker compose up -d

up: ## 上线：一键起基础设施 + 后端 + 前端
	docker compose --profile app up -d

build: ## 打包：一键产出 backend/target/app.jar 与 frontend/dist
	docker compose --profile build run --rm backend-build
	docker compose --profile build run --rm frontend-build

build-backend: ## 只打包后端
	docker compose --profile build run --rm backend-build

build-frontend: ## 只打包前端
	docker compose --profile build run --rm frontend-build

down: ## 停止全部容器（保留数据卷）
	docker compose --profile app down

logs: ## 跟踪应用日志
	docker compose --profile app logs -f --tail=200

ps: ## 查看容器状态
	docker compose --profile app ps
