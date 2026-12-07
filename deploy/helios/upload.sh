#!/bin/sh
scp -P 2222 "$(dirname "$0")/../../build/libs/islab.war" s465887@helios.cs.ifmo.ru:islab/islab.war