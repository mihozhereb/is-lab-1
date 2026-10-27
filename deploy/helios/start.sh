#!/bin/sh
. $HOME/islab/env.sh
nohup $WF/bin/standalone.sh -b 127.0.0.1 -bmanagement 127.0.0.1 -Djboss.socket.binding.port-offset=16000 > $HOME/islab/server.out 2>&1 &
echo "start http://127.0.0.1:24080/islab/"
