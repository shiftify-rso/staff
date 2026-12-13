{{- define "staff.labels" -}}
{{ include "staff.selectorLabels" . }}
app.kubernetes.io/part-of: shiftify
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
helm.sh/chart: {{ printf "%s-%s" .Chart.Name .Chart.Version }}
{{- end }}

{{/* component: the database Jobs (charts/service-db) are also named staff */}}
{{- define "staff.selectorLabels" -}}
app.kubernetes.io/name: staff
app.kubernetes.io/component: api
{{- end }}

{{- define "staff.image" -}}
{{- if .Values.image.digest -}}
{{ .Values.image.repository }}@{{ .Values.image.digest }}
{{- else -}}
{{ .Values.image.repository }}:{{ .Values.image.tag | default .Chart.AppVersion }}
{{- end -}}
{{- end }}
