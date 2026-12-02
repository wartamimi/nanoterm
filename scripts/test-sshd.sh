#!/usr/bin/env bash
# Starts a throwaway OpenSSH server for the :ssh integration tests and prints the environment
# variables the tests read. Needs root (creates a local test user) and openssh-server installed.
#
#   eval "$(sudo scripts/test-sshd.sh)"   # then: ./gradlew :ssh:test
#
# Nothing here is a real credential: the user and password exist only on the test machine.
set -euo pipefail

PORT="${NANOTERM_TEST_SSH_PORT:-2222}"
USER_NAME="nanotest"
PASSWORD="nanotest-$(head -c 9 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')"
DIR="$(mktemp -d /tmp/nanoterm-sshd.XXXXXX)"
chmod 755 "$DIR"

id "$USER_NAME" >/dev/null 2>&1 || useradd -m -s /bin/bash "$USER_NAME"
echo "$USER_NAME:$PASSWORD" | chpasswd

ssh-keygen -q -t ed25519 -N '' -f "$DIR/ssh_host_ed25519_key"
ssh-keygen -q -t ed25519 -N '' -C nanoterm-test -f "$DIR/client_ed25519"
ssh-keygen -q -t ed25519 -N 'correct horse' -C nanoterm-test-enc -f "$DIR/client_ed25519_enc"
install -d -m 700 -o "$USER_NAME" "/home/$USER_NAME/.ssh"
cat "$DIR/client_ed25519.pub" "$DIR/client_ed25519_enc.pub" > "/home/$USER_NAME/.ssh/authorized_keys"
chown "$USER_NAME" "/home/$USER_NAME/.ssh/authorized_keys"; chmod 600 "/home/$USER_NAME/.ssh/authorized_keys"
chmod 644 "$DIR"/client_ed25519 "$DIR"/client_ed25519_enc  # readable by the (non-root) test JVM

mkdir -p /run/sshd
cat > "$DIR/sshd_config" <<CONF
Port $PORT
ListenAddress 127.0.0.1
HostKey $DIR/ssh_host_ed25519_key
PidFile $DIR/sshd.pid
PasswordAuthentication yes
KbdInteractiveAuthentication no
PubkeyAuthentication yes
PermitRootLogin no
UsePAM yes
AllowTcpForwarding yes
Subsystem sftp internal-sftp
LogLevel ERROR
CONF
"$(command -v sshd || echo /usr/sbin/sshd)" -f "$DIR/sshd_config" -E "$DIR/sshd.log"

echo "export NANOTERM_TEST_SSH_HOST=127.0.0.1"
echo "export NANOTERM_TEST_SSH_PORT=$PORT"
echo "export NANOTERM_TEST_SSH_USER=$USER_NAME"
echo "export NANOTERM_TEST_SSH_PASSWORD='$PASSWORD'"
echo "export NANOTERM_TEST_SSH_KEY=$DIR/client_ed25519"
echo "export NANOTERM_TEST_SSH_KEY_ENC=$DIR/client_ed25519_enc"
echo "export NANOTERM_TEST_SSH_KEY_ENC_PASSPHRASE='correct horse'"
echo "export NANOTERM_TEST_SSH_HOSTKEY_PUB=$DIR/ssh_host_ed25519_key.pub"
echo "export NANOTERM_TEST_SSH_DIR=$DIR"
