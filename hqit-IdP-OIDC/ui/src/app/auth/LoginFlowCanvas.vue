<template>
  <canvas ref="canvasRef" class="flow-canvas" aria-hidden="true" />
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'

const canvasRef = ref<HTMLCanvasElement | null>(null)

let raf = 0
let running = false
let onResize: (() => void) | null = null

onMounted(() => {
  const canvas = canvasRef.value
  if (!canvas) return
  const ctx = canvas.getContext('2d', { alpha: false })
  if (!ctx) return

  type Orb = {
    x: number
    y: number
    vx: number
    vy: number
    ax: number
    ay: number
    tax: number
    tay: number
    kickIn: number
    moodIn: number
    chase: number
    target: number
    agility: number
    hue: number
    thue: number
    sat: number
    tsat: number
    radius: number
    tradius: number
    lookIn: number
  }
  const HUES = [168, 186, 198, 214, 248, 272, 28]
  const rollKick = (o: Orb) => {
    const s = o.agility * 0.00000028
    o.tax = (Math.random() * 2 - 1) * s
    o.tay = (Math.random() * 2 - 1) * s
    o.kickIn = 700 + Math.random() * 2600
  }
  const rollMood = (o: Orb, index: number) => {
    const r = Math.random()
    o.chase = r < 0.4 ? 1 : r < 0.72 ? -1 : 0
    o.target = (index + 1 + ((Math.random() * (orbs.length - 1)) | 0)) % orbs.length
    o.moodIn = 1800 + Math.random() * 4800
  }
  const rollLook = (o: Orb) => {
    o.thue = HUES[(Math.random() * HUES.length) | 0] + (Math.random() * 12 - 6)
    o.tsat = 42 + Math.random() * 28
    o.tradius = 150 + Math.random() * 130
    o.lookIn = 1800 + Math.random() * 4200
  }
  const orbs: Orb[] = [
    {
      x: 0.44,
      y: 0.48,
      vx: 0.00005,
      vy: 0.00003,
      ax: 0,
      ay: 0,
      tax: 0,
      tay: 0,
      kickIn: 0,
      moodIn: 0,
      chase: 1,
      target: 1,
      agility: 1.35,
      hue: 198,
      thue: 198,
      sat: 48,
      tsat: 48,
      radius: 190,
      tradius: 190,
      lookIn: 0,
    },
    {
      x: 0.52,
      y: 0.54,
      vx: -0.00003,
      vy: -0.00002,
      ax: 0,
      ay: 0,
      tax: 0,
      tay: 0,
      kickIn: 400,
      moodIn: 900,
      chase: -1,
      target: 0,
      agility: 0.78,
      hue: 248,
      thue: 248,
      sat: 44,
      tsat: 44,
      radius: 170,
      tradius: 170,
      lookIn: 800,
    },
    {
      x: 0.5,
      y: 0.4,
      vx: 0.00002,
      vy: -0.00004,
      ax: 0,
      ay: 0,
      tax: 0,
      tay: 0,
      kickIn: 900,
      moodIn: 1400,
      chase: 1,
      target: 0,
      agility: 1.05,
      hue: 168,
      thue: 168,
      sat: 50,
      tsat: 50,
      radius: 160,
      tradius: 160,
      lookIn: 400,
    },
  ]
  orbs.forEach(rollKick)
  orbs.forEach((o, i) => rollMood(o, i))
  orbs.forEach(rollLook)

  const resize = () => {
    const dpr = Math.min(window.devicePixelRatio || 1, 1.5)
    canvas.width = Math.floor(window.innerWidth * dpr)
    canvas.height = Math.floor(window.innerHeight * dpr)
    canvas.style.width = `${window.innerWidth}px`
    canvas.style.height = `${window.innerHeight}px`
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
  }

  onResize = resize
  resize()
  window.addEventListener('resize', resize)

  let t = 0
  let last = performance.now()
  running = true

  const stepOrbs = (dt: number) => {
    const minDist = 0.1
    const softMax = 0.2
    const hardMax = 0.26
    for (let i = 0; i < orbs.length; i++) {
      for (let j = i + 1; j < orbs.length; j++) {
        const a = orbs[i]
        const b = orbs[j]
        const dx = b.x - a.x
        const dy = b.y - a.y
        const dist = Math.hypot(dx, dy) + 0.0001
        const nx = dx / dist
        const ny = dy / dist
        if (dist < minDist) {
          const push = ((minDist - dist) / minDist) * 0.0000009 * dt
          a.vx -= nx * push
          a.vy -= ny * push
          b.vx += nx * push
          b.vy += ny * push
        } else if (dist > softMax) {
          const pull = (dist - softMax) * 0.0000014 * dt
          a.vx += nx * pull
          a.vy += ny * pull
          b.vx -= nx * pull
          b.vy -= ny * pull
          const closing = a.vx * nx + a.vy * ny - (b.vx * nx + b.vy * ny)
          if (closing > 0) {
            a.vx -= nx * closing * 0.3
            a.vy -= ny * closing * 0.3
            b.vx += nx * closing * 0.3
            b.vy += ny * closing * 0.3
          }
        }
      }
    }

    orbs.forEach((o, index) => {
      o.kickIn -= dt
      o.moodIn -= dt
      o.lookIn -= dt
      if (o.kickIn <= 0) rollKick(o)
      if (o.moodIn <= 0) rollMood(o, index)
      if (o.lookIn <= 0) rollLook(o)
      let dh = o.thue - o.hue
      if (dh > 180) dh -= 360
      if (dh < -180) dh += 360
      o.hue = (o.hue + dh * 0.012 + 360) % 360
      o.sat += (o.tsat - o.sat) * 0.012
      o.radius += (o.tradius - o.radius) * 0.01
      o.ax += (o.tax - o.ax) * 0.04
      o.ay += (o.tay - o.ay) * 0.04
      o.vx += o.ax * dt
      o.vy += o.ay * dt
      const other = orbs[o.target] || orbs[(index + 1) % orbs.length]
      if (o.chase !== 0 && other !== o) {
        const ox = other.x - o.x
        const oy = other.y - o.y
        const od = Math.hypot(ox, oy) + 0.0001
        let mood = o.chase
        if (mood < 0 && od > softMax) mood = 0.35
        const chase = mood * o.agility * 0.00000016 * dt
        o.vx += (ox / od) * chase
        o.vy += (oy / od) * chase
      }
      o.vx *= 0.985
      o.vy *= 0.985
      const speed = Math.hypot(o.vx, o.vy)
      const cap = 0.0002 * o.agility
      if (speed > cap) {
        o.vx *= cap / speed
        o.vy *= cap / speed
      }
      o.x += o.vx * dt
      o.y += o.vy * dt
      if (o.x < 0.08) o.vx += 0.000012
      if (o.x > 0.92) o.vx -= 0.000012
      if (o.y < 0.1) o.vy += 0.000012
      if (o.y > 0.9) o.vy -= 0.000012
      o.x = Math.min(0.94, Math.max(0.06, o.x))
      o.y = Math.min(0.92, Math.max(0.08, o.y))
    })

    for (let i = 0; i < orbs.length; i++) {
      for (let j = i + 1; j < orbs.length; j++) {
        const a = orbs[i]
        const b = orbs[j]
        const lx = b.x - a.x
        const ly = b.y - a.y
        const ld = Math.hypot(lx, ly) + 0.0001
        if (ld > hardMax) {
          const extra = (ld - hardMax) / 2
          const lnx = lx / ld
          const lny = ly / ld
          a.x += lnx * extra
          a.y += lny * extra
          b.x -= lnx * extra
          b.y -= lny * extra
          const sep = a.vx * lnx + a.vy * lny - (b.vx * lnx + b.vy * lny)
          if (sep > 0) {
            a.vx -= lnx * sep
            a.vy -= lny * sep
            b.vx += lnx * sep
            b.vy += lny * sep
          }
        }
      }
    }
  }

  const tick = (now: number) => {
    if (!running) return
    const dt = Math.min(32, now - last)
    last = now
    const w = window.innerWidth
    const h = window.innerHeight
    t += dt * 0.0002
    stepOrbs(dt)

    ctx.setTransform(
      Math.min(window.devicePixelRatio || 1, 1.5),
      0,
      0,
      Math.min(window.devicePixelRatio || 1, 1.5),
      0,
      0
    )
    ctx.filter = 'none'
    ctx.globalAlpha = 1
    ctx.fillStyle = '#060a12'
    ctx.fillRect(0, 0, w, h)

    const breathe = 0.88 + 0.12 * Math.sin(t * 0.35)
    ctx.save()
    ctx.filter = 'blur(88px)'
    ctx.globalCompositeOperation = 'lighter'
    for (const o of orbs) {
      ctx.fillStyle = `hsla(${o.hue}, ${o.sat}%, 58%, ${0.2 * breathe})`
      ctx.beginPath()
      ctx.arc(o.x * w, o.y * h, o.radius, 0, Math.PI * 2)
      ctx.fill()
    }
    ctx.restore()

    raf = requestAnimationFrame(tick)
  }
  raf = requestAnimationFrame(tick)
})

onBeforeUnmount(() => {
  running = false
  cancelAnimationFrame(raf)
  if (onResize) window.removeEventListener('resize', onResize)
})
</script>

<style scoped>
.flow-canvas {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  display: block;
  background: #060a12;
}
</style>
