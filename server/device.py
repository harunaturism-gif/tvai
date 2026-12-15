"""Generate one scoped device credential, not an upstream provider key."""
import hashlib
import secrets


def digest(token: str) -> str:
    return hashlib.sha256(token.encode("ascii")).hexdigest()


if __name__ == "__main__":
    token = secrets.token_urlsafe(32)
    print("Token privado para o telemóvel (copie agora):", token)
    print("Hash SHA-256 para a lista de permissões do servidor:", digest(token))
