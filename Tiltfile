# -*- mode: Python -*-
# staff in the local kind cluster. Loaded by infra's Tiltfile:
#   cd ../../infra && make up PROFILE=all SERVICES=staff
# Paths below are relative to this file's folder.
load('../../infra/tilt/service_db.Tiltfile', 'service_db')

rest = service_db('staff', helm('chart', name='staff', namespace='shiftify-dev', values=['chart/values-dev.yaml']))
k8s_yaml(rest)

local_resource('staff-jar', 'bash ./gradlew bootJar',
               deps=['build.gradle.kts', 'settings.gradle.kts', 'gradle', 'gradlew', 'src/main'],
               labels=['staff'], allow_parallel=True)
docker_build('shiftify/staff', '.', target='dev', only=['Dockerfile', 'build/libs/staff-0.1.0-SNAPSHOT.jar'])

k8s_resource('staff', labels=['staff'],
             resource_deps=['staff-jar', 'staff-db-ready', 'realm-shiftify-dev', 'gateway'],
             objects=['staff:httproute:shiftify-dev', 'staff-jwt:securitypolicy:shiftify-dev'])

k8s_resource(new_name='staff-topic', labels=['staff'], resource_deps=['kafka'],
             objects=['staff.employee.v1:kafkatopic:platform'])

local_resource('staff-event-schema', 'bash scripts/register-dev-schema.sh',
               deps=['scripts/register-dev-schema.sh', 'contracts/events/employee.created.v1.schema.json'],
               labels=['staff'], resource_deps=['apicurio', 'kafka-connect'])
