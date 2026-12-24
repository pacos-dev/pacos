#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
version=$(mvn "$@" -q -f pacos-config/pom.xml help:evaluate -Dexpression=project.version -DforceStdout -Dstyle.color=never)
case "$version" in
    *-SNAPSHOT) repository=snapshotRepository ;;
    [0-9]*) repository=repository ;;
    *) echo "Cannot determine manifest version: $version" >&2; exit 1 ;;
esac
id=$(mvn "$@" -q -f pacos-config/pom.xml help:evaluate -Dexpression=project.distributionManagement.$repository.id -DforceStdout -Dstyle.color=never)
url=$(mvn "$@" -q -f pacos-config/pom.xml help:evaluate -Dexpression=project.distributionManagement.$repository.url -DforceStdout -Dstyle.color=never)
case "$url" in
    https://*) ;;
    *) echo "Invalid manifest repository URL: $url" >&2; exit 1 ;;
esac
exec mvn "$@" -pl pacos-config org.apache.maven.plugins:maven-deploy-plugin:3.1.1:deploy-file@deploy-json "-Dmanifest.repository.id=$id" "-Dmanifest.repository.url=$url"
