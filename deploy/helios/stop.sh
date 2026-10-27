#!/bin/sh
. $HOME/islab/env.sh
$WF/bin/jboss-cli.sh -c --controller=127.0.0.1:25990 --command=shutdown
