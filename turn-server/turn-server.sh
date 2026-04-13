#!/bin/bash
# coturn TURN Server Management Script
# HomeEdge Media Relay

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONFIG_FILE="$SCRIPT_DIR/coturn.conf"
USERDB_FILE="/var/lib/turn/turndb"

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

log_info() {
    echo -e "${GREEN}[INFO]${NC} $1"
}

log_warn() {
    echo -e "${YELLOW}[WARN]${NC} $1"
}

log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

check_root() {
    if [[ $EUID -ne 0 ]]; then
        log_error "This script must be run as root"
        exit 1
    fi
}

install_coturn() {
    log_info "Installing coturn..."

    if command -v apt-get &> /dev/null; then
        apt-get update
        apt-get install -y coturn
    elif command -v yum &> /dev/null; then
        yum install -y coturn
    elif command -v brew &> /dev/null; then
        brew install coturn
    else
        log_error "Unsupported package manager"
        exit 1
    fi

    log_info "coturn installed successfully"
}

configure_coturn() {
    log_info "Configuring coturn..."

    if [ ! -f "$CONFIG_FILE" ]; then
        log_error "Configuration file not found: $CONFIG_FILE"
        exit 1
    fi

    mkdir -p "$(dirname "$USERDB_FILE")"
    cp "$CONFIG_FILE" /etc/turnserver.conf

    if command -v systemctl &> /dev/null; then
        systemctl daemon-reload
        systemctl enable coturn
        systemctl restart coturn
    fi

    log_info "coturn configured successfully"
}

create_user() {
    local username=$1
    local password=$2

    if [ -z "$username" ] || [ -z "$password" ]; then
        log_error "Usage: create_user <username> <password>"
        exit 1
    fi

    log_info "Creating TURN user: $username"

    turnadmin -a -u "$username" -p "$password" -r "homeedge.local"

    log_info "User created successfully"
}

delete_user() {
    local username=$1

    if [ -z "$username" ]; then
        log_error "Usage: delete_user <username>"
        exit 1
    fi

    log_info "Deleting TURN user: $username"

    turnadmin -d -u "$username"

    log_info "User deleted successfully"
}

list_users() {
    log_info "Listing TURN users..."
    turnadmin -L
}

generate_credentials() {
    local username="device_$((RANDOM % 10000))"
    local password=$(openssl rand -base64 24 | tr -dc 'a-zA-Z0-9' | head -c 16)

    echo "Username: $username"
    echo "Password: $password"
    echo ""
    echo "To create this user, run:"
    echo "  ./turn-server.sh create-user $username $password"
}

check_status() {
    log_info "Checking coturn status..."

    if command -v systemctl &> /dev/null; then
        systemctl status coturn --no-pager || true
    fi

    if command -v ss &> /dev/null; then
        echo ""
        log_info "Active ports:"
        ss -ulnp | grep -E '(3478|5349)' || true
    fi
}

start_turn_server() {
    log_info "Starting coturn server..."
    turnserver -c /etc/turnserver.conf -v
}

main() {
    local command=${1:-help}

    case $command in
        install)
            check_root
            install_coturn
            configure_coturn
            ;;
        configure)
            check_root
            configure_coturn
            ;;
        create-user)
            check_root
            create_user "$2" "$3"
            ;;
        delete-user)
            check_root
            delete_user "$2"
            ;;
        list-users)
            list_users
            ;;
        generate-creds)
            generate_credentials
            ;;
        status)
            check_status
            ;;
        start)
            check_root
            start_turn_server
            ;;
        help|--help|-h)
            echo "HomeEdge TURN Server Management"
            echo ""
            echo "Usage:"
            echo "  $0 install              Install and configure coturn"
            echo "  $0 configure            Configure coturn only"
            echo "  $0 create-user <u> <p> Create a TURN user"
            echo "  $0 delete-user <u>      Delete a TURN user"
            echo "  $0 list-users           List all TURN users"
            echo "  $0 generate-creds       Generate random credentials"
            echo "  $0 status               Check server status"
            echo "  $0 start                Start TURN server"
            echo "  $0 help                 Show this help"
            ;;
        *)
            log_error "Unknown command: $command"
            $0 help
            exit 1
            ;;
    esac
}

main "$@"
