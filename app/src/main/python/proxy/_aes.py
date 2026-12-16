"""
AES-CTR shim.

Prefers `cryptography` if available (desktop / Docker). On Android it uses
`javax.crypto` (Conscrypt) through Chaquopy, which gives hardware-accelerated
AES without shipping a native Python wheel. Everywhere else it falls back to a
ctypes wrapper over the system OpenSSL `libcrypto` for environments where
installing `cryptography` is painful (Entware on routers, embedded boxes
without a Rust toolchain). The public surface mimics the small subset of
`cryptography.hazmat.primitives.ciphers` that this project actually uses:
    Cipher(algorithms.AES(key), modes.CTR(iv)).encryptor().update(data)
"""
from __future__ import annotations

try:
    from cryptography.hazmat.primitives.ciphers import (  # noqa: F401
        Cipher, algorithms, modes,
    )
except ImportError:
    try:
        from ._aes_android import Cipher, algorithms, modes  # noqa: F401
    except ImportError:
        from ._aes_ctypes import Cipher, algorithms, modes  # noqa: F401
