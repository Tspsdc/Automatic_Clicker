package com.example.autoclicker.util

import android.graphics.Path
import com.example.autoclicker.model.ActionType
import java.util.Random
import kotlin.math.sqrt

/**
 * 反外挂检测核心引擎。
 *
 * 游戏反作弊系统主要检测以下特征：
 * 1. 完全相同的像素坐标 → 坐标微调
 * 2. 机械化的固定时间间隔 → 高斯分布延迟
 * 3. 直线滑动路径 → 贝塞尔曲线插值
 * 4. 固定点击时长 → 时长随机化
 * 5. 没有停顿间隔 → 随机思考暂停
 *
 * 防护等级:
 * - OFF:    不启用（原始行为）
 * - LOW:    轻度随机化，适合低风险场景
 * - MEDIUM: 中度随机化，平衡安全性和精准度（推荐）
 * - HIGH:   高度随机化，最高安全性，可能略微降低精度
 */
object HumanEmulator {

    enum class Level(val label: String) {
        OFF("关闭"),
        LOW("低"),
        MEDIUM("中"),
        HIGH("高")
    }

    /** 全局反检测等级，默认中等 */
    @Volatile var level: Level = Level.MEDIUM

    private val rng = Random()

    /** 生成 [origin, bound) 范围内的随机 Long（java.util.Random 在 Android 上不支持范围参数） */
    private fun randomLong(origin: Long, bound: Long): Long {
        val range = bound - origin
        return origin + ((rng.nextLong() ushr 1) % range)
    }

    // ────────────────────────────────────
    // 坐标微调
    // ────────────────────────────────────

    /**
     * 对触摸坐标施加微小随机偏移，模拟人类手指的自然抖动。
     * 每次调用产生不同偏移量，偏移方向随机。
     */
    fun jitterPosition(x: Float, y: Float, screenWidth: Int, screenHeight: Int): Pair<Float, Float> {
        if (level == Level.OFF) return Pair(x, y)

        val amplitudePx = when (level) {
            Level.LOW -> 4f
            Level.MEDIUM -> 7f
            Level.HIGH -> 12f
            else -> 0f
        }

        val jx = (rng.nextGaussian().toFloat() * amplitudePx / 2.5f)
            .coerceIn(-amplitudePx, amplitudePx)
        val jy = (rng.nextGaussian().toFloat() * amplitudePx / 2.5f)
            .coerceIn(-amplitudePx, amplitudePx)

        return Pair(
            (x + jx).coerceIn(0f, (screenWidth - 1).toFloat()),
            (y + jy).coerceIn(0f, (screenHeight - 1).toFloat())
        )
    }

    // ────────────────────────────────────
    // 时长随机化
    // ────────────────────────────────────

    /**
     * 返回指定动作的人类化执行时长（毫秒）。
     * 不同动作类型有不同的基础时长和随机范围。
     */
    fun getActionDuration(actionType: ActionType, baseDurationMs: Long?): Long {
        if (level == Level.OFF) {
            return when (actionType) {
                ActionType.CLICK -> 50L
                ActionType.LONG_PRESS -> baseDurationMs ?: 800L
                ActionType.SWIPE -> baseDurationMs ?: 500L
            }
        }

        return when (actionType) {
            ActionType.CLICK -> {
                val range = when (level) {
                    Level.LOW -> 40L..80L
                    Level.MEDIUM -> 35L..110L
                    Level.HIGH -> 28L..145L
                    else -> 50L..50L
                }
                randomLong(range.first, range.last + 1)
            }
            ActionType.LONG_PRESS -> {
                val base = baseDurationMs ?: 800L
                val variance = when (level) {
                    Level.LOW -> 0.12
                    Level.MEDIUM -> 0.25
                    Level.HIGH -> 0.35
                    else -> 0.0
                }
                val jitter = (base * variance * rng.nextGaussian()).toLong()
                (base + jitter).coerceIn(base / 2, base * 3 / 2)
            }
            ActionType.SWIPE -> {
                val base = baseDurationMs ?: 500L
                val variance = when (level) {
                    Level.LOW -> 0.10
                    Level.MEDIUM -> 0.22
                    Level.HIGH -> 0.35
                    else -> 0.0
                }
                val jitter = (base * variance * rng.nextGaussian()).toLong()
                (base + jitter).coerceIn(base / 2, base * 3 / 2)
            }
        }
    }

    // ────────────────────────────────────
    // 延迟随机化（高斯分布）
    // ────────────────────────────────────

    /**
     * 用高斯分布替代均匀分布生成延迟。
     * 人类反应时间近似正态分布，而非均匀分布。
     */
    fun jitterDelay(baseMs: Long): Long {
        if (level == Level.OFF) return baseMs

        val stdDev = when (level) {
            Level.LOW -> baseMs * 0.10
            Level.MEDIUM -> baseMs * 0.22
            Level.HIGH -> baseMs * 0.35
            else -> 0.0
        }

        val gaussian = rng.nextGaussian() * stdDev
        val result = (baseMs + gaussian).toLong()

        // 绝对下限 10ms，上限 baseMs * 2（防止极端值）
        return result.coerceIn(10, (baseMs * 2).coerceAtLeast(50))
    }

    // ────────────────────────────────────
    // 随机思考暂停
    // ────────────────────────────────────

    /**
     * 判断是否应该在当前步骤前插入"思考"暂停。
     * 返回 0 表示不插入，否则返回暂停毫秒数。
     *
     * 切换动作类型后暂停概率更高（模拟人类切换操作模式时的延迟）。
     */
    fun thinkingPauseMs(prevActionType: ActionType?, currentActionType: ActionType): Long {
        if (level == Level.OFF) return 0L

        val baseProbability = when (level) {
            Level.LOW -> 0.03f
            Level.MEDIUM -> 0.07f
            Level.HIGH -> 0.12f
            else -> 0f
        }

        // 跨动作类型的切换增加额外概率（比如点击后滑动，人类会有反应延迟）
        val transitionBonus = if (prevActionType != null && prevActionType != currentActionType) 0.06f else 0f
        val probability = (baseProbability + transitionBonus).coerceAtMost(0.25f)

        if (rng.nextFloat() < probability) {
            return when (level) {
                Level.LOW -> randomLong(400, 1500)
                Level.MEDIUM -> randomLong(500, 2500)
                Level.HIGH -> randomLong(600, 3500)
                else -> 0L
            }
        }
        return 0L
    }

    // ────────────────────────────────────
    // 贝塞尔曲线滑动路径
    // ────────────────────────────────────

    /**
     * 生成带随机曲率的人类化滑动路径。
     *
     * - OFF: 直线 (lineTo)
     * - LOW 及以上: 三次贝塞尔曲线，控制点垂直于直线偏移
     *
     * 偏移方向随机（左弯/右弯），偏移量与滑动距离和等级成正比。
     */
    fun generateCurvedPath(
        startX: Float, startY: Float,
        endX: Float, endY: Float
    ): Path {
        val path = Path()
        path.moveTo(startX, startY)

        if (level == Level.OFF || (startX - endX).let { it * it } + (startY - endY).let { it * it } < 400f) {
            // 极短距离直接用直线
            path.lineTo(endX, endY)
            return path
        }

        val dx = endX - startX
        val dy = endY - startY
        val distance = sqrt(dx * dx + dy * dy)

        val maxOffset = when (level) {
            Level.LOW -> distance * 0.04f
            Level.MEDIUM -> distance * 0.10f
            Level.HIGH -> distance * 0.18f
            else -> 0f
        }

        // 垂直于直线的单位向量
        val perpX = -dy / distance
        val perpY = dx / distance

        // 两个控制点的偏移量（随机方向和大小）
        val offset1 = (if (rng.nextBoolean()) 1f else -1f) *
                (maxOffset * 0.3f + rng.nextFloat() * maxOffset * 0.7f)
        val offset2 = (if (rng.nextBoolean()) 1f else -1f) *
                (maxOffset * 0.3f + rng.nextFloat() * maxOffset * 0.7f)

        // 三次贝塞尔: P0=起点, P3=终点, P1=1/3处控制点, P2=2/3处控制点
        val cp1x = startX + dx * 0.33f + perpX * offset1
        val cp1y = startY + dy * 0.33f + perpY * offset1
        val cp2x = startX + dx * 0.66f + perpX * offset2
        val cp2y = startY + dy * 0.66f + perpY * offset2

        path.cubicTo(cp1x, cp1y, cp2x, cp2y, endX, endY)
        return path
    }

    // ────────────────────────────────────
    // 循环级变异
    // ────────────────────────────────────

    /**
     * 在循环之间增加额外延迟，避免循环间隔完全一致。
     * 返回追加的延迟毫秒数。
     */
    fun loopIntervalJitter(intervalMs: Long): Long {
        if (level == Level.OFF || intervalMs <= 0) return 0L

        val jitterRatio = when (level) {
            Level.LOW -> 0.05
            Level.MEDIUM -> 0.12
            Level.HIGH -> 0.22
            else -> 0.0
        }

        val jitter = (intervalMs * jitterRatio * rng.nextGaussian()).toLong()
        return jitter.coerceIn(-intervalMs / 3, intervalMs / 3)
    }
}
