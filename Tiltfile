# Loaded by the infra Tiltfile with PROFILE=all SERVICES=staff.
staff_manifests = helm('deploy/chart', name='staff', namespace='shiftify-dev',
                       values=['deploy/chart/values-dev.yaml'])
k8s_yaml(staff_manifests)
local_resource('staff-jar', 'bash ./gradlew bootJar',
               deps=['build.gradle.kts', 'settings.gradle.kts', 'gradle', 'gradlew', 'src/main'],
               labels=['staff'], allow_parallel=True)
docker_build('shiftify/staff', '.', target='dev', only=['Dockerfile', 'build/libs/staff-0.1.0-SNAPSHOT.jar'])

local_resource('staff-db-secrets', 'bash scripts/dev-secrets.sh',
               deps=['scripts/dev-secrets.sh'], labels=['staff'], resource_deps=['namespaces'])
k8s_resource('staff-db', labels=['staff'],
             resource_deps=['postgres-images', 'staff-db-secrets'])
k8s_resource('staff', labels=['staff'],
             resource_deps=['staff-jar', 'staff-db', 'realm-shiftify-dev', 'gateway'],
             objects=['staff:httproute:shiftify-dev', 'staff-jwt:securitypolicy:shiftify-dev'])
k8s_resource('staff-db-outbox-cleanup', labels=['staff'], resource_deps=['staff'],
             pod_readiness='ignore')

local_resource('staff-event-schema', 'bash scripts/register-dev-schema.sh',
               deps=['scripts/register-dev-schema.sh', 'contracts/events/employee.created.v1.schema.json'],
               labels=['staff'], resource_deps=['kafka-connect', 'apicurio'])

k8s_resource(new_name='staff-cdc', labels=['staff'],
             resource_deps=['staff', 'kafka-connect', 'staff-event-schema'],
             objects=[
                 'staff-db-debezium:publication:shiftify-dev',
                 'staff-db-debezium-reader:role:shiftify-dev',
                 'staff-db-debezium-reader:rolebinding:shiftify-dev',
                 'staff.employee.v1:kafkatopic:platform',
                 'staff-db-outbox:kafkaconnector:platform',
             ])
