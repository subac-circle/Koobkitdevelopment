# livekit-credentials

Z6a. verify_jwt = true. Input { url, key, secret } -> { ok } | { ok:false, error: url|key|rejected|unreachable|save|auth }.
Tests the credentials with LiveKit ListRooms, then calls RPC save_my_livekit as the caller (secret -> Vault).
