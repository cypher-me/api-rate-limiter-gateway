--[[
  Sliding-window rate limiter — atomic Lua script executed via Redis EVAL / EVALSHA.

  Implements a fixed-window counter with automatic TTL expiry, which provides
  deterministic, low-latency rate limiting suitable for high-throughput API
  gateways.  For a true sliding-window log, replace with a ZADD / ZREMRANGEBYSCORE
  pattern (higher memory cost, more precise).

  KEYS[1]  = rate-limit counter key  (e.g. "rl:order-route:user:alice")
  ARGV[1]  = limit                   (integer, e.g. "100")
  ARGV[2]  = window duration seconds (integer, e.g. "60")

  Returns a three-element array:
    [1]  allowed   = 1 if the request is permitted, 0 if it should be blocked
    [2]  remaining = requests still available in this window  (0 when blocked)
    [3]  ttl       = seconds until the window resets

  Atomicity guarantee:
    The entire INCR + TTL assignment is a single Lua execution.  Redis
    processes Lua scripts as a single command — no other command can interleave
    between the INCR and the EXPIRE, eliminating the classic TOCTOU race.
--]]

local key    = KEYS[1]
local limit  = tonumber(ARGV[1])
local window = tonumber(ARGV[2])

-- Atomically increment the counter.
local current = redis.call("INCR", key)

-- On first increment, set the expiry for the window.
-- KEEPTTL is not used here because we want the window to start from
-- the first request, not slide per-request.
if current == 1 then
    redis.call("EXPIRE", key, window)
end

-- Retrieve the actual TTL (may differ slightly from `window` if the key
-- already existed from a previous window that had not yet expired).
local ttl = redis.call("TTL", key)
if ttl < 0 then
    -- Key exists but has no expiry (should not happen, but be defensive).
    redis.call("EXPIRE", key, window)
    ttl = window
end

local remaining = math.max(0, limit - current)

if current <= limit then
    return {1, remaining, ttl}
else
    return {0, 0, ttl}
end
# window guard
# ttl guard
