#!/usr/bin/env python3
"""Create and check authorized CosyVoice or prepaid Volcengine 2.0 voices."""

import argparse
import base64
import http.client
import io
import json
import os
from pathlib import Path
import re
import uuid
import wave


def setting(name):
    value = os.environ.get(name)
    if not value:
        raise ValueError(f"缺少环境变量 {name}")
    if not value.isascii() or not value.isprintable():
        raise ValueError(f"环境变量 {name} 包含无效字符")
    return value


def sample(path):
    with path.open("rb") as stream:
        data = stream.read(10_000_001)
    if len(data) > 10_000_000:
        raise ValueError("录音超出 10 MB")
    try:
        with wave.open(io.BytesIO(data), "rb") as wav:
            if wav.getnchannels() != 1 or wav.getsampwidth() != 2 or wav.getnframes() == 0:
                raise ValueError("需要非空的单声道 16 bit PCM WAV")
            if len(wav.readframes(wav.getnframes())) != wav.getnframes() * 2:
                raise ValueError("录音内容不完整")
    except (wave.Error, EOFError) as exc:
        raise ValueError("无法读取 WAV") from exc
    return base64.b64encode(data).decode("ascii")


def post(host, path, headers, body):
    connection = http.client.HTTPSConnection(host, timeout=60)
    try:
        connection.request("POST", path, json.dumps(body), {"Content-Type": "application/json", **headers})
        response = connection.getresponse()
        if response.status != 200:
            raise ValueError(f"服务返回 HTTP {response.status}，请检查账号、配额和样本要求")
        return json.load(response)
    finally:
        connection.close()


def aliyun(name, audio):
    workspace = setting("DASHSCOPE_WORKSPACE")
    if not re.fullmatch(r"[A-Za-z0-9-]+", workspace):
        raise ValueError("业务空间 ID 不合法")
    if audio:
        if not re.fullmatch(r"[a-zA-Z0-9]{1,10}", name):
            raise ValueError("阿里云音色前缀需为 1 到 10 位字母或数字")
        params = {"action": "create_voice", "target_model": "cosyvoice-v3-flash",
                  "prefix": name, "audio": "data:audio/wav;base64," + audio}
    else:
        params = {"action": "query_voice", "voice_id": name}
    response = post(f"{workspace}.cn-beijing.maas.aliyuncs.com", "/api/v1/services/audio/tts/customization",
                    {"Authorization": "Bearer " + setting("DASHSCOPE_API_KEY")},
                    {"model": "voice-enrollment", "input": params})
    output = response.get("output") or {}
    if audio and output.get("voice_id"):
        return {"voiceName": output["voice_id"], "status": "SUBMITTED"}
    if not audio and output.get("status"):
        return {"voiceName": name, "status": output["status"]}
    raise ValueError("阿里云返回中缺少音色编号或状态")


def volcengine(name, audio):
    if not re.fullmatch(r"S_[a-zA-Z0-9_-]+", name):
        raise ValueError("请输入已购买的火山引擎 S_ 音色槽位")
    params = {"speaker_id": name}
    if audio:
        params["audio"] = {"data": audio, "format": "wav"}
    action = "voice_clone" if audio else "get_voice"
    response = post("openspeech.bytedance.com", "/api/v3/tts/" + action,
                    {"X-Api-Key": setting("VOLCENGINE_API_KEY"), "X-Api-Request-Id": str(uuid.uuid4())},
                    params)
    if response.get("speaker_id") != name:
        raise ValueError("火山引擎返回的音色编号与请求不符")
    return {"voiceName": name, "status": response.get("status", "SUBMITTED" if audio else "UNKNOWN")}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("provider", choices=["aliyun", "volcengine"])
    parser.add_argument("action", choices=["create", "status"])
    parser.add_argument("name", help="阿里云创建用前缀，查询用完整音色编号；火山引擎用已有 S_ 槽位")
    parser.add_argument("--wav", type=Path)
    parser.add_argument("--authorized", action="store_true", help="确认本人或已获录音者授权，允许上传并承担费用")
    args = parser.parse_args(argv)
    if args.action == "create" and (not args.authorized or not args.wav):
        parser.error("创建需要 --wav 和 --authorized 以确认授权上传")
    if args.action == "status" and (args.wav or args.authorized):
        parser.error("状态查询无需上传录音")
    try:
        provider = aliyun if args.provider == "aliyun" else volcengine
        print(json.dumps(provider(args.name, sample(args.wav) if args.wav else None)))
    except (http.client.HTTPException, OSError):
        parser.error("无法读取录音或连接服务，提交结果不明时请先查询控制台")
    except ValueError as exc:
        parser.error(str(exc))


if __name__ == "__main__":
    main()
