# Temporary Contabo deployment

The same application image continues to serve separate Poland and Italy instances.
CI and release publication run on GitHub-hosted `ubuntu-24.04`. Deployment alone runs
on a Contabo Docker host with the labels `self-hosted`, `linux`, `eagle-eye`, `contabo`.
The label prevents the old server's runner from receiving Contabo deployments.

## Before merging

Merged PRs trigger deployment. Complete host preparation before merging the migration
branches in either application repository. Preparing these branches does not move data,
modify DNS, register a runner or start services.

1. Install Docker Engine and Compose 2.23.1+ on the Linux Contabo host. Create the
   external Docker network `backbone` if it is absent.
2. Transfer the host-local general `compose.yaml` separately. Its Mongo, Kafka and
   inline APISIX configuration remain outside Git. Keep database and broker ports
   private. The application manifest publishes no host port.
3. Securely transfer or create `/etc/eagle-eye/pl.env` and `/etc/eagle-eye/it.env`.
   Preserve the shared `eagle_eye` database, country collections, topics and groups.
   Keep consumption disabled until data restoration and routing have been checked.
4. Transfer the collector's `/etc/eagle-eye-collector/pl.env` and `it.env` separately.
   Keep collection disabled during preparation; source registry settings belong to
   that service. Do not copy secrets into a repository.
5. To preserve data, stop old collectors first, then consumers and Mongo/Kafka before
   taking consistent volume backups. Restore only into empty destination volumes,
   using the same image versions. Preserve the Kafka cluster ID with its restored
   data. A fresh broker has no previous messages or consumer offsets. Keep the old
   volumes and backups until the new host has been verified.
6. Start the new infrastructure with the host-local general Compose. Neither
   application's deployment workflow deploys infrastructure.
7. Register a NEW organization runner with a separate name and state volume. Do not
   transfer the old runner's registration. The existing bootstrap can be used:

   ```bash
   EAGLE_EYE_RUNNER_NAME=eagle-eye-contabo-runner \
   EAGLE_EYE_RUNNER_WORK=/opt/eagle-eye-contabo-runner/_work \
     bash .github/scripts/setup-runner.sh
   ```

   Supply a short-lived organization registration token at the hidden prompt. In
   organization Settings > Actions > Runners, add the custom label `contabo` to the
   NEW runner. Keep that label off the old host. Give its runner group access to
   both application repositories and restrict this Docker-enabled runner to trusted
   deployment workflows. Both repositories' pinned shared actions must remain
   accessible to their callers, including GitHub-hosted CI.

The existing environment variables `EAGLE_EYE_ENV_DIR` and
`EAGLE_EYE_COLLECTOR_ENV_DIR` can override host env directories. Defaults remain
unchanged. No service addresses change when all containers share `backbone` on one
host: `mongo:27017` and `kafka:9092` continue to resolve there.

## Cutover and verification

After the prepared workflow changes are installed, deploy from `main`. Verify both
country containers and gateway routing before enabling consumption, then collection.
The old collectors must remain stopped before enabling the new ones. Application
container logs rotate at 10 MB, three files each; host infrastructure and runner log
rotation must also be configured on the host.

APISIX should forward `/api/feeds` and `/api/feeds/*` to the appropriate country alias,
selected by `nationId=pl` or `nationId=it`. Its configuration stays inline in the
host's general Compose file. Test through a restricted gateway or SSH tunnel:

```bash
curl --fail-with-body --get 'http://127.0.0.1:19080/api/feeds/search' \
  --data-urlencode 'nationId=pl' --data-urlencode 'keyword=Katowice'
```

This example assumes a laptop SSH tunnel from port 19080 to the server's gateway
port 9080. Configure the domain and HTTPS before switching public traffic. Confirm
restored history and one collection-to-Kafka-to-Mongo cycle before decommissioning
anything. Host installation, backup and maintenance scripts remain separate local
operator assets; this repository contains no populated host configuration.

## Return to the original host

Stop Contabo collectors and consumers before restarting the old services. Change
the deployment selector to the intended old runner and revert gateway/DNS routing.
The old database becomes stale after new writes on Contabo: preserve those writes
with an explicit reverse migration, rather than blindly restarting a stale copy.
Never delete volumes during rollback or run both sets of collectors simultaneously.
