/**
 * 语音壳（方案 A 的 I/O 适配层）：浏览器 Web Speech API 实现。
 * <p>
 * 三层降级在调用方组装：
 * <ol>
 *   <li>ASR 不可用（Firefox / Safari 早期版本）→ 文字输入框（面板始终存在）；</li>
 *   <li>TTS 不可用 → 纯字幕模式（文字照样流式上屏）；</li>
 *   <li>都不支持 → 完整文字对话，功能不受损。</li>
 * </ol>
 * 后续要接百炼 Paraformer/CosyVoice 流式接口时，只需替换这两个类实现，组件不动。
 */

export function getSpeechRecognitionCtor(): any | null {
  if (typeof window === "undefined") {
    return null;
  }
  return (window as any).SpeechRecognition ?? (window as any).webkitSpeechRecognition ?? null;
}

export function isTtsSupported(): boolean {
  return typeof window !== "undefined" && "speechSynthesis" in window;
}

/**
 * 流式文本按句切分器：delta 累积，凑满整句（。！？；!?;换行）立刻吐出。
 * TTS 边生成边播的关键——不等整段回答生成完才开始发声。
 */
export class SentenceSplitter {
  private buffer = "";

  feed(delta: string): string[] {
    if (!delta) {
      return [];
    }
    this.buffer += delta;
    // 保留句尾标点切分；Markdown 标题/列表换行也作为断句点
    const parts = this.buffer.split(/(?<=[。！？；!?;\n])/);
    this.buffer = parts.pop() ?? "";
    return parts.filter((s) => s.trim().length > 0);
  }

  /** 收尾：把剩余不足一句的内容吐出（done 事件时调用） */
  flush(): string {
    const rest = this.buffer;
    this.buffer = "";
    return rest.trim();
  }

  reset(): void {
    this.buffer = "";
  }
}

/**
 * TTS 播放队列：句子入队，按顺序播；打断即清空队列并 cancel。
 */
export class TtsSpeaker {
  private queue: string[] = [];

  private playing = false;

  /** 播报状态变化回调（用于暂停 ASR、显示「正在播报」状态） */
  onSpeakingChange?: (speaking: boolean) => void;

  get speaking(): boolean {
    return this.playing;
  }

  enqueue(sentence: string): void {
    if (!sentence.trim()) {
      return;
    }
    this.queue.push(sentence.trim());
    this.drain();
  }

  /** 立刻打断：清空队列 + 停止当前播报 */
  cancel(): void {
    this.queue = [];
    if (isTtsSupported()) {
      window.speechSynthesis.cancel();
    }
    this.setSpeaking(false);
  }

  private drain(): void {
    if (!isTtsSupported()) {
      return;
    }
    if (this.playing || this.queue.length === 0) {
      return;
    }
    const sentence = this.queue.shift()!;
    const utterance = new SpeechSynthesisUtterance(sentence);
    utterance.lang = "zh-CN";
    utterance.rate = 1.05;
    utterance.onend = () => {
      if (this.queue.length > 0) {
        this.drain();
      } else {
        this.setSpeaking(false);
      }
    };
    utterance.onerror = () => {
      this.setSpeaking(false);
    };
    this.setSpeaking(true);
    window.speechSynthesis.speak(utterance);
  }

  private setSpeaking(value: boolean): void {
    if (this.playing !== value) {
      this.playing = value;
      this.onSpeakingChange?.(value);
    }
  }
}

export interface VoiceRecognizerHandlers {
  onInterim?: (text: string) => void;
  onFinal?: (text: string) => void;
  onError?: (message: string) => void;
}

/**
 * 浏览器语音识别（ASR）。为避免 TTS 回声，播报期间调用方应先 stop() 再 start()。
 */
export class VoiceRecognizer {
  private recognition: any = null;

  private listening = false;

  readonly supported: boolean;

  constructor(private readonly handlers: VoiceRecognizerHandlers) {
    this.supported = getSpeechRecognitionCtor() != null;
  }

  get isListening(): boolean {
    return this.listening;
  }

  start(): void {
    const Ctor = getSpeechRecognitionCtor();
    if (!Ctor || this.listening) {
      return;
    }
    const recognition = new Ctor();
    recognition.lang = "zh-CN";
    recognition.continuous = true;
    recognition.interimResults = true;
    recognition.onresult = (event: any) => {
      let interim = "";
      for (let i = event.resultIndex; i < event.results.length; i++) {
        const result = event.results[i];
        if (result.isFinal) {
          const text = (result[0]?.transcript ?? "").trim();
          if (text) {
            this.handlers.onFinal?.(text);
          }
        } else {
          interim += result[0]?.transcript ?? "";
        }
      }
      if (interim) {
        this.handlers.onInterim?.(interim);
      }
    };
    recognition.onerror = (event: any) => {
      if (event?.error === "not-allowed" || event?.error === "service-not-allowed") {
        this.listening = false;
        this.handlers.onError?.("麦克风权限被拒绝，已降级为文字输入");
      } else if (event?.error === "no-speech") {
        // 静默超时属正常现象，不打扰用户
      } else {
        this.handlers.onError?.(`语音识别异常：${event?.error ?? "unknown"}`);
      }
    };
    recognition.onend = () => {
      // continuous 模式下浏览器可能自行 end（如静默超时），标记为停止
      this.listening = false;
    };
    this.recognition = recognition;
    try {
      recognition.start();
      this.listening = true;
    } catch (e) {
      // start 在已运行时抛 InvalidStateError，忽略
    }
  }

  stop(): void {
    if (!this.listening || !this.recognition) {
      return;
    }
    try {
      this.recognition.stop();
    } catch (ignore) {
      // 已停止时 stop 可能抛异常
    }
    this.listening = false;
  }
}
