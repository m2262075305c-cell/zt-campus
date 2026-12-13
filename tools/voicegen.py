#!/usr/bin/env python3
# 生成兜底语音片段：edge-tts（微软神经语音 zh-CN-XiaoxiaoNeural）一次性合成 mp3，
# ffmpeg 去首尾静音并压到 32kbps 单声道，输出 app/src/main/assets/voice/。
#
# 用法：python tools\voicegen.py
# 前提：pip install edge-tts；ffmpeg 在 .tools\ffmpeg\ffmpeg.exe。
#
# 注意：这是开发机上的一次性生成工具（联网合成发生在生成时）；
# 打进 App 的是静态 mp3，应用运行时完全不联网。
# 片段表必须与 data/VoiceSpeech.java 的 VALID 表一致，改一边就要改另一边。
import asyncio
import os
import subprocess
import sys

import edge_tts

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'voice')
RAW_DIR = os.path.join(ROOT, '.tools', 'voicegen-raw')
FFMPEG = os.path.join(ROOT, '.tools', 'ffmpeg', 'ffmpeg.exe')
VOICE = 'zh-CN-XiaoxiaoNeural'

DIGITS = '零一二三四五六七八九'


def num_text(n):
    if n < 10:
        return DIGITS[n]
    if n == 10:
        return '十'
    if n < 20:
        return '十' + DIGITS[n % 10]
    s = DIGITS[n // 10] + '十'
    if n % 10:
        s += DIGITS[n % 10]
    return s


def build_table():
    table = {'n%d' % i: num_text(i) for i in range(60)}
    table.update({
        'u_yue': '月', 'u_ri': '日', 'u_zhou': '周',
        'u_dian': '点', 'u_fen': '分', 'u_zheng': '整',
        'p_alert': '考试提醒',
        'p_mingtian': '明天有考试',
        'p_houtian': '后天有考试',
        'p_tianhou': '天后有考试',
        'p_xiaoshi': '小时后有考试',
        'p_yimen': '一门课程',
        'p_kaoshi': '考试',
        'p_shijian': '时间',
        'p_didian': '地点',
        'p_daiding': '地点待定',
        'p_zhunbei': '请提前准备好证件与考试用品',
        'p_chakan': '课程与地点的详细信息，请打开昭院通查看',
        'p_test': '语音播报测试。考试提醒触发时，会像这样读出课程、时间与地点。',
    })
    return table


async def synth_one(sem, cid, text):
    raw = os.path.join(RAW_DIR, cid + '.mp3')
    if os.path.exists(raw) and os.path.getsize(raw) > 500:
        return  # 断点续跑：已有原始文件就跳过
    async with sem:
        for attempt in range(3):
            try:
                await edge_tts.Communicate(text, VOICE).save(raw)
                return
            except Exception:
                if attempt == 2:
                    raise
                await asyncio.sleep(2)


async def synth_all(table):
    os.makedirs(RAW_DIR, exist_ok=True)
    sem = asyncio.Semaphore(4)
    await asyncio.gather(*(synth_one(sem, cid, text) for cid, text in table.items()))


def encode_all(table):
    os.makedirs(OUT_DIR, exist_ok=True)
    # 去首尾静音：areverse 包一层让 silenceremove 同时作用于尾部。
    trim = ('silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.05,'
            'areverse,'
            'silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.05,'
            'areverse')
    for cid in table:
        subprocess.run(
            [FFMPEG, '-y', '-loglevel', 'error', '-i', os.path.join(RAW_DIR, cid + '.mp3'),
             '-af', trim, '-ac', '1', '-ar', '22050', '-c:a', 'libmp3lame', '-b:a', '32k',
             os.path.join(OUT_DIR, cid + '.mp3')],
            check=True)
    # 片段间停顿：0.3 秒静音
    subprocess.run(
        [FFMPEG, '-y', '-loglevel', 'error', '-f', 'lavfi', '-i', 'anullsrc=r=22050:cl=mono',
         '-t', '0.3', '-c:a', 'libmp3lame', '-b:a', '32k', os.path.join(OUT_DIR, 'pause.mp3')],
        check=True)


def main():
    if not os.path.exists(FFMPEG):
        sys.exit('找不到 ' + FFMPEG + '，先把 ffmpeg.exe 放到该路径')
    table = build_table()
    print('合成 %d 条片段（%s）...' % (len(table), VOICE))
    asyncio.run(synth_all(table))
    print('转码压缩 ...')
    encode_all(table)
    total = sum(os.path.getsize(os.path.join(OUT_DIR, f))
                for f in os.listdir(OUT_DIR) if f.endswith('.mp3'))
    count = len([f for f in os.listdir(OUT_DIR) if f.endswith('.mp3')])
    print('完成：%d 个片段，共 %d 字节（%d KB），输出到 %s' % (count, total, total // 1024, OUT_DIR))
    print('请与 VoiceSpeech.java 的 VALID 表核对（应为 80：n0~n59 + 6 单位 + 13 短语 + pause）。')


if __name__ == '__main__':
    main()
