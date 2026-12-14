import numpy as np, wave, sys
SR = 44100
rng = np.random.default_rng(66)

def env_exp(n, tau):
    t = np.arange(n) / SR
    return np.exp(-t / tau)

def damped(freq, dur, tau, phase=0.0):
    n = int(dur * SR); t = np.arange(n) / SR
    return np.sin(2 * np.pi * freq * t + phase) * np.exp(-t / tau)

def bandnoise(n, lo, hi):
    x = rng.standard_normal(n)
    X = np.fft.rfft(x); f = np.fft.rfftfreq(n, 1 / SR)
    X[(f < lo) | (f > hi)] = 0
    return np.fft.irfft(X, n)

def place(buf, sig, at):
    i = int(at * SR)
    buf[i:i + len(sig)] += sig[:max(0, len(buf) - i)]

def norm(x, peak):
    return x / (np.max(np.abs(x)) + 1e-9) * peak

def save(name, x):
    x = np.clip(x, -1, 1)
    with wave.open(name, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype(np.int16).tobytes())

# --- LATCH: plastic. Two brittle clicks (the clip seating, then the face settling).
def plastic_click(strength, f0):
    n = int(0.06 * SR)
    tik = bandnoise(n, 2500, 9000) * env_exp(n, 0.0035)
    body = damped(f0, 0.06, 0.012) * 0.7 + damped(f0 * 1.9, 0.06, 0.008) * 0.4
    return (tik * 0.9 + body) * strength
buf = np.zeros(int(0.22 * SR))
place(buf, plastic_click(1.0, 2300), 0.0)
place(buf, plastic_click(0.55, 1700), 0.055)
place(buf, damped(260, 0.08, 0.02) * 0.25, 0.07)      # small hollow thud of the housing
save('sfx_latch.wav', norm(buf, 0.85))

# --- EJECT: metal. Release clack, spring ring, rail slide, soft stop.
buf = np.zeros(int(0.55 * SR))
mode = [(1210, 0.060), (2870, 0.040), (4210, 0.030), (5630, 0.022)]
clack = sum(damped(f, 0.3, tau) * a for (f, tau), a in zip(mode, [1.0, 0.7, 0.5, 0.3]))
n = int(0.03 * SR)
transient = np.zeros_like(clack); transient[:n] = bandnoise(n, 1200, 7000) * env_exp(n, 0.004)
place(buf, (clack + transient * 0.8), 0.0)
# spring: a short fast-decaying shimmer
spring = (damped(4980, 0.25, 0.07) * 0.35 + damped(5320, 0.25, 0.09) * 0.3 + damped(6100, 0.25, 0.05) * 0.2)
spring *= 1 + 0.35 * np.sin(2 * np.pi * 46 * np.arange(len(spring)) / SR)
place(buf, spring, 0.035)
# rail slide: quiet filtered rasp while the face comes off
n = int(0.17 * SR)
slide = bandnoise(n, 900, 3200) * np.hanning(n) * 0.22
place(buf, slide, 0.08)
# stop: dull metal tap
place(buf, damped(640, 0.15, 0.03) * 0.5 + damped(1480, 0.15, 0.02) * 0.3, 0.27)
save('sfx_eject.wav', norm(buf, 0.9))

# --- STATION CHANGE: a light vinyl-style crackle instead of a static burst.
dur = 0.38
n = int(dur * SR)
buf = np.zeros(n)
# a faint, quickly fading hiss bed
hiss = bandnoise(n, 1500, 7000) * np.exp(-np.arange(n) / SR / 0.11) * 0.05
buf += hiss
# sparse little pops, each a tiny decaying tick; fewer and softer toward the end
t_pops = np.sort(rng.uniform(0, dur * 0.85, 22))
for tp in t_pops:
    amp = rng.uniform(0.25, 1.0) * (1 - tp / dur) ** 1.3
    m = int(0.006 * SR)
    pop = bandnoise(m, 1800, 8500) * env_exp(m, rng.uniform(0.0008, 0.0022)) * amp
    place(buf, pop, tp)
save('sfx_station_blip.wav', norm(buf, 0.6))
print('ok')
