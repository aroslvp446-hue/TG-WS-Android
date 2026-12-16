"""
Android `javax.crypto` (Conscrypt) AES-CTR shim.

Implements the same tiny subset of the `cryptography` API used by the proxy:

    Cipher(algorithms.AES(key), modes.CTR(iv)).encryptor().update(data)

`javax.crypto` is available on every Android device and is backed by
Conscrypt, so AES runs at native speed without shipping a native Python
extension. The `Cipher.update(byte[])` call releases the GIL while it runs.
"""
from __future__ import annotations

try:
    from javax.crypto import Cipher as _JCipher
    from javax.crypto.spec import SecretKeySpec as _JSecretKeySpec
    from javax.crypto.spec import IvParameterSpec as _JIvParameterSpec
except Exception as exc:  # not running under Chaquopy / Android
    raise ImportError("javax.crypto is unavailable") from exc


class algorithms:
    class AES:
        __slots__ = ("key",)

        def __init__(self, key: bytes):
            key = bytes(key)
            if len(key) not in (16, 24, 32):
                raise ValueError("AES key must be 16/24/32 bytes")
            self.key = key


class modes:
    class CTR:
        __slots__ = ("iv",)

        def __init__(self, iv: bytes):
            iv = bytes(iv)
            if len(iv) != 16:
                raise ValueError("CTR IV must be 16 bytes")
            self.iv = iv


class _CtrStream:
    __slots__ = ("_ctx",)

    def __init__(self, key: bytes, iv: bytes):
        ctx = _JCipher.getInstance("AES/CTR/NoPadding")
        ctx.init(
            _JCipher.ENCRYPT_MODE,
            _JSecretKeySpec(key, "AES"),
            _JIvParameterSpec(iv),
        )
        self._ctx = ctx

    def update(self, data: bytes) -> bytes:
        if not data:
            return b""
        out = self._ctx.update(bytes(data))
        if out is None:
            return b""
        return bytes(out)


class Cipher:
    __slots__ = ("_key", "_iv")

    def __init__(self, algorithm, mode):
        if not isinstance(algorithm, algorithms.AES):
            raise TypeError("only AES is supported")
        if not isinstance(mode, modes.CTR):
            raise TypeError("only CTR mode is supported")
        self._key = algorithm.key
        self._iv = mode.iv

    def encryptor(self) -> _CtrStream:
        return _CtrStream(self._key, self._iv)

    # CTR is symmetric — decryption == encryption with the same keystream.
    decryptor = encryptor
