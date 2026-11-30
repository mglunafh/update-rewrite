# Update Plan

## Containerized verification

Real application launches complement automated tests. Docker Compose runs the
aggregator and three independent instances of a reusable downstream
application. Each downstream container has its own hostname and independently
configurable response delays and failures.

The same smoke scenarios run against the Palantir-built baseline images and
the `bootBuildImage` target images. The migration must preserve image names,
environment variables, JVM options, ports, health checks, and runtime
permissions where applicable.
