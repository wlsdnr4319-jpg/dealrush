"""컨테이너별 CPU·메모리 사용량을 Prometheus 형식으로 내보내는 작은 exporter.

cAdvisor 가 containerd snapshotter 환경에서 컨테이너를 인식하지 못해 직접 만들었다.
- 컨테이너 이름: Docker API(/containers/json, unix socket)
- CPU 누적 사용 시간: cgroup v1 cpuacct.usage (ns)
- 메모리: cgroup v1 memory.usage_in_bytes - total_inactive_file
"""
import http.client
import json
import socket
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

CGROUP = "/host-cgroup"


class UnixHTTPConnection(http.client.HTTPConnection):
    def __init__(self, path):
        super().__init__("localhost")
        self.path = path

    def connect(self):
        self.sock = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        self.sock.connect(self.path)


def containers():
    conn = UnixHTTPConnection("/var/run/docker.sock")
    conn.request("GET", "/containers/json")
    data = json.loads(conn.getresponse().read())
    conn.close()
    return [(c["Id"], c["Names"][0].lstrip("/")) for c in data]


def read(path):
    try:
        with open(path) as f:
            return f.read()
    except OSError:
        return None


def metrics():
    lines = [
        "# TYPE container_cpu_usage_seconds_total counter",
        "# TYPE container_memory_working_set_bytes gauge",
    ]
    for cid, name in containers():
        usage = read(f"{CGROUP}/cpuacct/docker/{cid}/cpuacct.usage")
        if usage:
            lines.append(f'container_cpu_usage_seconds_total{{name="{name}"}} {int(usage) / 1e9}')
        mem = read(f"{CGROUP}/memory/docker/{cid}/memory.usage_in_bytes")
        stat = read(f"{CGROUP}/memory/docker/{cid}/memory.stat") or ""
        if mem:
            inactive = 0
            for line in stat.splitlines():
                if line.startswith("total_inactive_file "):
                    inactive = int(line.split()[1])
            lines.append(f'container_memory_working_set_bytes{{name="{name}"}} {max(0, int(mem) - inactive)}')
    return "\n".join(lines) + "\n"


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        body = metrics().encode()
        self.send_response(200)
        self.send_header("Content-Type", "text/plain; version=0.0.4")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 9101), Handler).serve_forever()
