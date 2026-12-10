#!/usr/bin/env python3
"""BoardMouse LAN receiver. Use only on a trusted private network."""
import argparse
import json
import socket
import sys
from pynput.mouse import Controller, Button

mouse = Controller()
BUTTONS = {"left": Button.left, "right": Button.right, "middle": Button.middle}

def handle(client):
    reader = client.makefile("r", encoding="utf-8")
    for line in reader:
        try:
            msg = json.loads(line)
            kind = msg.get("type")
            if kind == "move":
                mouse.move(int(msg.get("dx", 0)), int(msg.get("dy", 0)))
            elif kind == "click":
                button = BUTTONS.get(msg.get("button", "left"))
                if button:
                    mouse.click(button)
            elif kind == "scroll":
                mouse.scroll(int(msg.get("dx", 0)), int(msg.get("dy", 0)))
        except (ValueError, TypeError, json.JSONDecodeError) as exc:
            print(f"Ignoring invalid command: {exc}", file=sys.stderr)

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=8765)
    args = parser.parse_args()
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as server:
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        server.bind((args.host, args.port))
        server.listen(5)
        print(f"BoardMouse listening on {args.host}:{args.port}")
        print("Use only on a trusted LAN; this prototype has no encryption or client authentication.")
        while True:
            client, addr = server.accept()
            print(f"Connected: {addr[0]}")
            try:
                with client:
                    handle(client)
            except (ConnectionError, OSError) as exc:
                print(f"Client disconnected: {exc}")

if __name__ == "__main__":
    main()
