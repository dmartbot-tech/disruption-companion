Paso	Clasificación	Razón	Riesgo	Control / Fallback
1. Extracción de intención del pasajero (ej. si pide reembolso o compensación en chat)	AI-assisted	El lenguaje natural es ambiguo; un LLM detecta matices mejor que reglas rígidas de palabras clave.	
Falso positivo/negativo al activar reglas de compensación (R4) o fuga de PII. 
Challenge_Diego_Martinez_SE_eX3.pdf

Sanitizar PII antes del prompt; mapear salida a un esquema JSON cerrado (boolean). Si falla el LLM, asumir false y ofrecer menú estructurado. 
Challenge_Diego_Martinez_SE_eX3.pdf

2. Consolidación de eventos operacionales	Determinístico	
Comparar timestamps y descartar sources_degraded requiere exactitud matemática y trazabilidad. 
Challenge_Diego_Martinez_SE_eX3.pdf

Usar datos obsoletos (LEGACY_MIRROR) y dar información falsa al pasajero. 
Challenge_Diego_Martinez_SE_eX3.pdf

Jerarquía fija de fuentes (OPS_CORE > AIRPORT_FEED) + validación de frescura. Si todas las fuentes fallan, derivar a humano (create_human_case). 
Challenge_Diego_Martinez_SE_eX3.pdf

3. Detección de impacto y evaluación de políticas (R1-R5)	Determinístico	
Las políticas son reglas versionadas y auditables; una alucinación aquí genera costo financiero o incumplimiento legal. 
Challenge_Diego_Martinez_SE_eX3.pdf

Aplicar una regla derogada (superseded_versions) o ignorar restricciones como menores de edad (R5). 
Challenge_Diego_Martinez_SE_eX3.pdf

Motor de reglas puro en Java validando version vigente y bloqueando ejecución automática si requires_human_approval == true. 
Challenge_Diego_Martinez_SE_eX3.pdf

4. Ejecución de rebooking / escalamiento	Determinístico	
Son acciones de escritura de alto impacto con efectos financieros y operativos. 
Challenge_Diego_Martinez_SE_eX3.pdf

Duplicar reservas por reintentos tras 503 o ejecutar cambios sin permiso. 
Challenge_Diego_Martinez_SE_eX3.pdf

Persistencia local de idempotency_key antes de invocar create_rebooking_request. Ante 503, marcar estado INDETERMINATE y abrir caso humano. 
Challenge_Diego_Martinez_SE_eX3.pdf

5. Redacción de notificación al pasajero	AI-assisted	
Transformar datos técnicos y políticas en un mensaje claro, empático y accionable reduce ansiedad y llamadas. 
Challenge_Diego_Martinez_SE_eX3.pdf

Que el modelo invente horarios, prometa compensaciones no aprobadas u omita policy_ref (error 422). 
Challenge_Diego_Martinez_SE_eX3.pdf

Output Guard determinístico: valida presencia de policy_ref y coincidencia exacta de números de vuelo/horas contra el contexto validado. Fallback: plantilla estática. 
Challenge_Diego_Martinez_SE_eX3.pdf

6. Resolución de casos con menores o compensación	Human	
Reglas de negocio (R4, R5) exigen validación humana por seguridad del menor e impacto económico. 
Challenge_Diego_Martinez_SE_eX3.pdf

Demora en atención si el agente humano recibe el caso sin contexto.	
create_human_case pre-empaqueta toda la evidencia verificada y la opción recomendada (01) para acelerar la resolución L2. 
Challenge_Diego_Martinez_SE_eX3.pdf