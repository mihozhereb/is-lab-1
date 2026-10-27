#!/bin/sh
cp "${1:-$HOME/islab/islab.war}" $HOME/islab/wildfly-40.0.1.Final/standalone/deployments/islab.war
