#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""本地 Ollama 兼容桩，只用于冒烟测试 AI 链路。

为什么需要它：AI 对话的价值不在「模型答得好不好」，而在
「会话是否落库、危机是否被识别、配额是否扣减、未成年是否被过滤」。
这些是后端的责任，与具体模型无关。用一个固定回显的桩把模型替换掉，
就能在无外网、无密钥的环境里验证整条链路。

启动：
    python scripts/ollama_stub.py 11434
然后后端用：
    --llm.provider=local --llm.local.base-url=http://127.0.0.1:11434
"""

import json
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 11434


class Handler(BaseHTTPRequestHandler):
    # 必须显式声明 1.1。BaseHTTPRequestHandler 默认是 HTTP/1.0，发完即关连接；
    # 而 JDK HttpClient 会复用连接，撞上「服务端已经关了」的那一瞬间就抛
    # 「HTTP/1.1 header parser received no bytes」，表现为 AI 断言偶发跳过。
    # 真实 Ollama 也是 1.1，桩要跟着对齐，否则测出来的问题不是被测系统的问题。
    protocol_version = "HTTP/1.1"

    def _json(self, obj, code=200):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path.startswith("/api/tags"):
            self._json({"models": [{"name": "stub:latest"}]})
            return
        self._json({"error": "not found"}, 404)

    def do_POST(self):
        length = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(length) if length else b"{}"
        try:
            payload = json.loads(raw.decode("utf-8"))
        except Exception:
            payload = {}

        if self.path.startswith("/api/chat"):
            msgs = payload.get("messages") or []
            last_user = ""
            for m in reversed(msgs):
                if m.get("role") == "user":
                    last_user = m.get("content") or ""
                    break
            # 固定句式回显：让测试能断言「回复确实经过后端落库」
            reply = ("[STUB] 我听到你说：" + last_user[:60] +
                     "。这里是一段固定的占位回复，用于验证会话与配额链路。")
            self._json({
                "model": payload.get("model", "stub"),
                "message": {"role": "assistant", "content": reply},
                "done": True,
                "prompt_eval_count": 64,
                "eval_count": 48,
            })
            return

        if self.path.startswith("/api/embeddings"):
            # 8 维固定向量：只保证形状正确，不参与真实语义计算
            self._json({"embedding": [0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8]})
            return

        self._json({"error": "not found"}, 404)

    def log_message(self, fmt, *args):
        pass


if __name__ == "__main__":
    print(f"Ollama 兼容桩已启动：http://127.0.0.1:{PORT}")
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
