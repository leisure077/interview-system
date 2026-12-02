"use client";

import { useId } from "react";
import "./moshi.css";

export type MoShiMood = "idle" | "thinking" | "speaking" | "sleeping" | "celebrate";

interface Props {
  mood: MoShiMood;
  size?: number;
  className?: string;
}

/** 小水獭「墨师」的配色（与参考图蓝色猫头鹰同一套视觉语言） */
const FUR_LIGHT = "#5b93e8";
const FUR_DARK = "#2b4e9e";
const INK = "#17254d";
const EYE_CYAN = "#3fe0f5";
const MUZZLE = "#f6e7cf";

/**
 * AI 导师「墨师」· 小水獭虚拟形象。
 *
 * 五种状态由 Agent SSE 事件 / 页面空闲计时驱动：
 *   idle      会话空闲            —— 呼吸浮动 + 眨眼
 *   thinking  模型 / 工具调用中    —— 半眯眼 + 托腮 + 问号气泡漂浮
 *   speaking  流式输出中          —— 张嘴说话 + 举笔书写 + 墨迹流动
 *   sleeping  长时间无操作         —— 闭眼小盹 + Zzz 逐颗上浮
 *   celebrate 学生答对            —— 眯眼笑 + 举爪 + 爱心星芒
 *
 * 所有状态共用同一个 viewBox 与身体坐标，切换表情时角色不会跳动。
 */
const MoShi = ({ mood, size = 64, className }: Props) => {
  // SVG 里 <defs> 的 id 在同一页面多个实例间必须唯一，否则渐变/毛笔会串。
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, "");
  const furId = `moshi-fur-${uid}`;
  const brushId = `moshi-brush-${uid}`;

  const isThinking = mood === "thinking";
  const isSpeaking = mood === "speaking";
  const isSleeping = mood === "sleeping";
  const isCelebrate = mood === "celebrate";
  const isAwake = !isSleeping;

  /** 右手（持笔手）在不同状态下的位置与姿势 */
  const arm = isSpeaking
    ? {
        brush: "translate(368 250) rotate(26) scale(0.88)",
        paw: "rotate(-18 362 254)",
        cx: 362,
        cy: 254,
        rx: 26,
        ry: 23.92,
        hand: { cx: 362, cy: 260, rx: 12, ry: 9.9 },
        writing: true,
      }
    : isCelebrate
      ? {
          brush: "translate(378 224) rotate(30) scale(0.85)",
          paw: "rotate(-24 366 218)",
          cx: 366,
          cy: 218,
          rx: 27,
          ry: 24.84,
          hand: { cx: 366, cy: 224, rx: 12.4, ry: 10.3 },
          writing: false,
        }
      : isSleeping
        ? {
            brush: "translate(376 324) rotate(12) scale(0.72)",
            paw: "rotate(0 368 308)",
            cx: 368,
            cy: 308,
            rx: 27,
            ry: 24.84,
            hand: null,
            writing: false,
          }
        : {
            brush: "translate(376 322) rotate(8) scale(0.85)",
            paw: "rotate(0 368 306)",
            cx: 368,
            cy: 306,
            rx: 27,
            ry: 24.84,
            hand: null,
            writing: false,
          };

  return (
    <svg
      viewBox="50 28 438 438"
      width={size}
      height={size}
      className={`moshi moshi-${mood}${className ? ` ${className}` : ""}`}
      role="img"
      aria-label={`墨师（${mood}）`}
    >
      <defs>
        <linearGradient id={furId} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor={FUR_LIGHT} />
          <stop offset="1" stopColor={FUR_DARK} />
        </linearGradient>

        <g id={brushId}>
          <path d="M0 0 L0 -100" stroke="#c98a4b" strokeWidth="14" strokeLinecap="round" />
          <path d="M0 -100 L0 -118" stroke="#2f3550" strokeWidth="17" strokeLinecap="round" />
          <path
            d="M-7 -118 L7 -118 C8 -142 4 -160 0 -172 C-4 -160 -8 -142 -7 -118 Z"
            fill="#1b1f33"
          />
          <path
            d="M0 -172 C-2 -160 2 -146 0 -134"
            fill="none"
            stroke="#3a4160"
            strokeWidth="3"
            strokeLinecap="round"
          />
        </g>
      </defs>

      {/* 脚掌 */}
      <path
        d="M180 400 C172 412 170 428 176 438 C182 448 196 452 210 452 C226 452 238 446 240 436
           C242 424 238 410 230 400 Z"
        fill="#f5a623"
        stroke={INK}
        strokeWidth="8"
        strokeLinejoin="round"
      />
      <path
        d="M198 424 L198 440 M212 424 L212 442"
        stroke={INK}
        strokeWidth="4"
        strokeLinecap="round"
        opacity="0.8"
      />
      <path
        d="M332 400 C340 412 342 428 336 438 C330 448 316 452 302 452 C286 452 274 446 272 436
           C270 424 274 410 282 400 Z"
        fill="#f5a623"
        stroke={INK}
        strokeWidth="8"
        strokeLinejoin="round"
      />
      <path
        d="M314 424 L314 440 M300 424 L300 442"
        stroke={INK}
        strokeWidth="4"
        strokeLinecap="round"
        opacity="0.8"
      />

      {/* 耳朵 */}
      <circle className="moshi-ear moshi-ear-left" cx="152" cy="140" r="26" fill={FUR_DARK} stroke={INK} strokeWidth="8" />
      <circle className="moshi-ear moshi-ear-right" cx="360" cy="140" r="26" fill={FUR_DARK} stroke={INK} strokeWidth="8" />

      {/* 身体 */}
      <path
        d="M256 96 C200 96 154 132 150 188 C147 216 153 242 168 262 C142 280 128 314 132 348
           C137 390 174 416 218 422 C240 425 272 425 294 422 C338 416 375 390 380 348
           C384 314 370 280 344 262 C359 242 365 216 362 188 C358 132 312 96 256 96 Z"
        fill={`url(#${furId})`}
        stroke={INK}
        strokeWidth="9"
        strokeLinejoin="round"
      />
      <path
        d="M256 256 C310 256 346 296 346 342 C346 386 306 416 256 416 C206 416 166 386 166 342
           C166 296 202 256 256 256 Z"
        fill="#e9f1ff"
      />

      {/* 持笔的右手 */}
      <g className={`moshi-arm${arm.writing ? " moshi-arm-write" : ""}`}>
        <use href={`#${brushId}`} transform={arm.brush} className="moshi-brush" />
        <g transform={arm.paw}>
          <ellipse
            cx={arm.cx}
            cy={arm.cy}
            rx={arm.rx}
            ry={arm.ry}
            fill={FUR_DARK}
            stroke={INK}
            strokeWidth="8"
          />
          {arm.hand && (
            <ellipse
              cx={arm.hand.cx}
              cy={arm.hand.cy}
              rx={arm.hand.rx}
              ry={arm.hand.ry}
              fill={MUZZLE}
              opacity="0.95"
            />
          )}
        </g>
      </g>

      {/* 答对：另一只爪子也举起来 */}
      {isCelebrate && (
        <g transform="rotate(24 146 218)">
          <ellipse cx="146" cy="218" rx="27" ry="24.84" fill={FUR_DARK} stroke={INK} strokeWidth="8" />
          <ellipse cx="146" cy="224" rx="12.4" ry="10.3" fill={MUZZLE} opacity="0.95" />
        </g>
      )}

      {/* 脸部 */}
      <g>
        {/* 眼睛 */}
        {isSleeping ? (
          <g className="moshi-eyes moshi-eyes-closed">
            <path
              d="M186 194 Q215 216 243 194"
              fill="none"
              stroke={INK}
              strokeWidth="9"
              strokeLinecap="round"
            />
            <path
              d="M269 194 Q297 216 325 194"
              fill="none"
              stroke={INK}
              strokeWidth="9"
              strokeLinecap="round"
            />
          </g>
        ) : isCelebrate ? (
          <g className="moshi-eyes moshi-eyes-happy">
            <path
              d="M186.62 214 Q215 186 243.38 214"
              fill="none"
              stroke={INK}
              strokeWidth="9"
              strokeLinecap="round"
            />
            <path
              d="M268.62 214 Q297 186 325.38 214"
              fill="none"
              stroke={INK}
              strokeWidth="9"
              strokeLinecap="round"
            />
          </g>
        ) : (
          <g className={`moshi-eyes${isThinking ? " is-thinking" : ""}`}>
            <g className="moshi-eye">
              <rect x="182" y="148" width="66" height="76" rx="33" fill={EYE_CYAN} stroke={INK} strokeWidth="8" />
              <ellipse cx="202.5" cy="170" rx="11.2" ry="8.4" fill="#ffffff" opacity="0.92" />
              <circle cx="226.2" cy="199.7" r="4.3" fill="#ffffff" opacity="0.55" />
            </g>
            <g className="moshi-eye">
              <rect x="264" y="148" width="66" height="76" rx="33" fill={EYE_CYAN} stroke={INK} strokeWidth="8" />
              <ellipse cx="284.5" cy="170" rx="11.2" ry="8.4" fill="#ffffff" opacity="0.92" />
              <circle cx="308.2" cy="199.7" r="4.3" fill="#ffffff" opacity="0.55" />
            </g>
            {isThinking && (
              <g className="moshi-lids">
                <path d="M182 148 L248 148 L248 170.8 Q215 181.8 182 170.8 Z" fill="#3f6fd0" />
                <path
                  d="M182 170.8 Q215 181.8 248 170.8"
                  fill="none"
                  stroke={INK}
                  strokeWidth="6"
                  strokeLinecap="round"
                />
                <path d="M264 148 L330 148 L330 170.8 Q297 181.8 264 170.8 Z" fill="#3f6fd0" />
                <path
                  d="M264 170.8 Q297 181.8 330 170.8"
                  fill="none"
                  stroke={INK}
                  strokeWidth="6"
                  strokeLinecap="round"
                />
              </g>
            )}
          </g>
        )}

        {/* 口鼻 */}
        <path
          d="M256 204 C289 204 315 224 315 248 C315 275 289 295 256 295 C223 295 197 275 197 248 C197 224 223 204 256 204 Z"
          fill={MUZZLE}
          stroke={INK}
          strokeWidth="7"
        />
        <path
          d="M239 233 C239 224 247 218 256 218 C265 218 273 224 273 233 C273 244 265 253 256 253 C247 253 239 244 239 233 Z"
          fill={INK}
        />

        {/* 嘴 */}
        {isSleeping ? (
          <ellipse cx="256" cy="270" rx="10" ry="8" fill="#5a1f2e" stroke={INK} strokeWidth="5" />
        ) : isThinking || isSpeaking || isCelebrate ? (
          <g className="moshi-mouth-group">
            <ellipse
              className="moshi-mouth"
              cx="256"
              cy="272"
              rx="27"
              ry="23"
              fill="#5a1f2e"
              stroke={INK}
              strokeWidth="6"
            />
            <ellipse cx="256" cy="285" rx="15" ry="10" fill="#e8788c" />
          </g>
        ) : (
          <path
            d="M240 264 Q248 275 256 264 Q264 275 272 264"
            fill="none"
            stroke={INK}
            strokeWidth="6"
            strokeLinecap="round"
          />
        )}

        {/* 腮红 */}
        {isAwake && (mood === "idle" || isCelebrate) && (
          <g className="moshi-blush">
            <ellipse cx="174" cy="272" rx="14" ry="9" fill="#ff9fb4" opacity="0.55" />
            <ellipse cx="338" cy="272" rx="14" ry="9" fill="#ff9fb4" opacity="0.55" />
          </g>
        )}

        {/* 胡须 */}
        <g className="moshi-whiskers" stroke={INK} strokeWidth="5" strokeLinecap="round" opacity="0.85" fill="none">
          <path d="M212 238 Q186 232 160 228" />
          <path d="M212 250 Q186 250 160 250" />
          <path d="M212 262 Q186 268 160 274" />
          <path d="M300 238 Q326 232 352 228" />
          <path d="M300 250 Q326 250 352 250" />
          <path d="M300 262 Q326 268 352 274" />
        </g>
      </g>

      {/* 思考：托腮的小爪子 */}
      {isThinking && (
        <g transform="rotate(16 196 296)">
          <g className="moshi-paw-chin">
            <ellipse cx="196" cy="296" rx="24" ry="22.08" fill={FUR_DARK} stroke={INK} strokeWidth="8" />
            <ellipse cx="196" cy="302" rx="11" ry="9.1" fill={MUZZLE} opacity="0.95" />
          </g>
        </g>
      )}

      {/* 学士帽 */}
      <g transform="rotate(-14 205 92)">
        <path
          d="M168 118 L168 92 C168 76 182 64 202 64 L224 64 C244 64 258 76 258 92 L258 118 Z"
          fill="#24408e"
          stroke={INK}
          strokeWidth="8"
          strokeLinejoin="round"
        />
        <path
          d="M144 62 L258 54 L266 76 L152 84 Z"
          fill="#2f5bb5"
          stroke={INK}
          strokeWidth="8"
          strokeLinejoin="round"
        />
        <path d="M266 76 L276 104" stroke={INK} strokeWidth="5" strokeLinecap="round" />
        <circle className="moshi-tassel" cx="278" cy="110" r="7" fill="#e8b04b" stroke={INK} strokeWidth="4" />
      </g>

      {/* 思考：问号气泡 */}
      {isThinking && (
        <g className="moshi-think-bubble" transform="translate(392 108)">
          <circle cx="0" cy="0" r="27" fill="#ffffff" opacity="0.94" stroke={INK} strokeWidth="6" />
          <circle cx="-30" cy="26" r="7" fill="#ffffff" opacity="0.88" stroke={INK} strokeWidth="5" />
          <circle cx="-52" cy="46" r="5" fill="#ffffff" opacity="0.82" stroke={INK} strokeWidth="4" />
          <path
            d="M-6.28 -13.04 C-6.28 -24.08 12.12 -24.08 12.12 -11.2 C12.12 -3.84 2 -2.92 2 4.44"
            fill="none"
            stroke={INK}
            strokeWidth="4.1"
            strokeLinecap="round"
          />
          <circle cx="2" cy="12.7" r="3.1" fill={INK} />
        </g>
      )}

      {/* 输出：抬笔书写的墨迹 */}
      {(isSpeaking || isCelebrate) && (
        <g className="moshi-ink" fill="none" stroke="#1b1f33" strokeLinecap="round">
          <path d="M404 118 C428 106 444 86 442 62" strokeWidth="8" opacity="0.9" />
          <path d="M428 124 C452 112 466 92 464 70" strokeWidth="6" opacity="0.6" />
          <circle cx="424" cy="150" r="6" fill="#1b1f33" opacity="0.5" stroke="none" />
        </g>
      )}

      {/* 输出 / 答对：星芒 */}
      {(isSpeaking || isCelebrate) && (
        <g className="moshi-sparkles" strokeLinejoin="round">
          <path
            d="M122 196.65 Q124.125 203.875 131.35 206 Q124.125 208.125 122 215.35 Q119.875 208.125 112.65 206 Q119.875 203.875 122 196.65 Z"
            fill="#ffb3c1"
            stroke={INK}
            strokeWidth="3"
          />
          <path
            d="M104 255.4 Q105.5 260.5 110.6 262 Q105.5 263.5 104 268.6 Q102.5 263.5 97.4 262 Q102.5 260.5 104 255.4 Z"
            fill="#ffd45e"
            stroke={INK}
            strokeWidth="3"
          />
          {isCelebrate && (
            <>
              <path
                d="M112 128.45 Q114.625 137.375 123.55 140 Q114.625 142.625 112 151.55 Q109.375 142.625 100.45 140 Q109.375 137.375 112 128.45 Z"
                fill="#ffd45e"
                stroke={INK}
                strokeWidth="3"
              />
              <path
                d="M402 122.65 Q404.125 129.875 411.35 132 Q404.125 134.125 402 141.35 Q399.875 134.125 392.65 132 Q399.875 129.875 402 122.65 Z"
                fill="#ffd45e"
                stroke={INK}
                strokeWidth="3"
              />
              <path
                d="M440 206.3 Q441.75 212.25 447.7 214 Q441.75 215.75 440 221.7 Q438.25 215.75 432.3 214 Q438.25 212.25 440 206.3 Z"
                fill="#ffb3c1"
                stroke={INK}
                strokeWidth="3"
              />
              <path
                d="M72 198.3 Q73.75 204.25 79.7 206 Q73.75 207.75 72 213.7 Q70.25 207.75 64.3 206 Q70.25 204.25 72 198.3 Z"
                fill="#ffb3c1"
                stroke={INK}
                strokeWidth="3"
              />
            </>
          )}
        </g>
      )}

      {/* 答对：爱心 */}
      {isCelebrate && (
        <path
          className="moshi-heart"
          d="M424 300 C444 318 460 334 460 348 C460 362 444 372 424 372 C404 372 388 362 388 348 C388 334 404 318 424 300 Z"
          fill="#ff8fa8"
          stroke={INK}
          strokeWidth="6"
        />
      )}

      {/* 休眠：Zzz */}
      {isSleeping && (
        <g className="moshi-zzz" fill="none" stroke="#8fb6ef" strokeLinecap="round" strokeLinejoin="round">
          <path className="moshi-z moshi-z1" d="M352 150 L367.75 150 L352 171 L367.75 171" strokeWidth="4.2" />
          <path className="moshi-z moshi-z2" d="M392 106 L404.3 106 L392 122.4 L404.3 122.4" strokeWidth="3.3" />
          <path className="moshi-z moshi-z3" d="M420 72 L429 72 L420 84 L429 84" strokeWidth="2.4" />
        </g>
      )}
    </svg>
  );
};

export default MoShi;
