# LedgerFlow — Histórico Diário de Posições, Fluxos Financeiros e Versionamento Histórico
## Especificação 2.0 — Business Analysis, User Stories, Prompt Engineering e Acceptance Criteria

**Tipo:** Especificação funcional e técnica (Red Team Hardened)  
**Prioridade:** Alta  
**Branch de implementação:** `feat/daily-position-history-versioning`  
**Base:** `main`  
**Banco de desenvolvimento:** NeonDB  
**Produção:** Não modificar; nenhum deploy autorizado.

---

# 1. Visão de negócio e objetivo

Implementar um mecanismo confiável, auditável, reproduzível e escalável de persistência, versionamento, reconstrução e consulta do histórico diário das posições financeiras de todas as carteiras pertencentes ao usuário.

O LedgerFlow deverá permitir consultar a evolução histórica de cada carteira, incluindo:

- Quantidade de cada ativo.
- Custo médio e custo de aquisição.
- Preço de fechamento ou valor de avaliação.
- Valor de mercado.
- P&L realizado e não realizado.
- Compras e vendas reconhecidas em cada data.
- Juros, cupons, amortizações e proventos recebidos.
- Eventos corporativos que alterem posições.
- Histórico originalmente calculado e histórico recalculado.
- Proveniência dos dados utilizados.
- Qualidade e completude de cada avaliação.

A solução deverá preservar integralmente os registros financeiros originais. Snapshots são projeções derivadas e reconstruíveis, não uma nova fonte de verdade contábil.

**Resultado de negócio:** permitir que o usuário saiba qual era a posição de sua carteira em qualquer data, como ela foi formada, quais dados e regras produziram o resultado e por que uma versão posterior eventualmente diverge da original.

# 2. Princípios e restrições arquiteturais

1. Não criar solução paralela para funcionalidades já existentes.
2. Não substituir serviços financeiros existentes sem justificativa técnica documentada.
3. Não duplicar regras de cálculo de posições, lotes, tributação, proventos, eventos corporativos ou caixa.
4. Não utilizar snapshots como única fonte para reconstrução histórica.
5. Não sobrescrever registros financeiros originais.
6. Não apagar versões históricas.
7. Não publicar reconstruções parcialmente consistentes.
8. Não considerar dados ausentes como valores zero.
9. Não assumir que todos os instrumentos possuem preço de fechamento diário.
10. Não misturar valores de moedas diferentes.
11. Não arredondar prematuramente valores financeiros.
12. Não alterar funcionalidades não relacionadas.
13. Não realizar deploy em produção.
14. Não presumir regras financeiras que não estejam implementadas ou documentadas.
15. Quando houver ambiguidade de negócio, registrar a questão e solicitar decisão antes de codificar.

# 3. Diagnóstico obrigatório da main

Antes de qualquer mudança estrutural, inspecionar a branch `main` e documentar o estado real do sistema.

## 3.1. Persistência e migrations

Inspecionar:

- `portfolio_position_snapshots`.
- `portfolio_cash_snapshots`.
- `portfolio_cash_ledger_entries`.
- `investment_transaction_audit_logs`.
- Migration `20261227-009-portfolio-daily-history.sql`.
- Migrations posteriores relacionadas a posições, lotes, transações, eventos, preços e caixa.
- Índices, constraints, triggers, relacionamentos e políticas de imutabilidade.

Verificar o estado atual antes de criar tabelas, campos, índices ou serviços. Reutilizar o que já existir.

## 3.2. Serviços e entidades

Inspecionar, no mínimo:

- `PortfolioCashLedgerService`.
- `InvestmentPositionProjectionService`.
- `PortfolioPositionViewService`.
- `PortfolioValuationService`.
- `PortfolioPosition`.
- `InvestmentLot`.
- `InvestmentLotAllocation`.
- `InvestmentTransaction` e seus repositories/services.
- Entidades de preços e observações de mercado.
- Entidades de câmbio.
- Entidades de proventos.
- Entidades de eventos corporativos.
- Entidades de pagamentos de renda fixa e fundos.
- Serviços de tributação, resgate, come-cotas e amortização relacionados.

Identificar a responsabilidade e a fonte de verdade de cada cálculo.

## 3.3. Movimentações e reconhecimento

Documentar como são registrados e processados:

- Compras e vendas.
- Liquidações.
- Transferências.
- Juros e cupons.
- Amortizações.
- Dividendos e JCP.
- Bonificações.
- Subscrições e direitos.
- Desdobramentos e grupamentos.
- Reduções de capital.
- Resgates e vencimentos.
- Come-cotas.
- Impostos, taxas e despesas.
- Correções, cancelamentos e reversões.

Identificar as diferenças de reconhecimento por classe de ativo e tipo de evento.

## 3.4. Correções e reconstruções

Identificar como alterações retroativas afetam:

- Transações.
- Lotes e alocações.
- Posições.
- Caixa.
- Preços.
- Câmbio.
- Proventos.
- Eventos corporativos.
- Avaliações e P&L.

Identificar os mecanismos de outbox, inbox, idempotência, revisão de cálculo e auditoria já existentes.

## 3.5. Segurança e concorrência

Identificar como o proprietário das carteiras é validado em serviços, repositories e endpoints. Verificar os mecanismos de lock e controle de concorrência usados nos serviços financeiros.

## 3.6. Trabalhos concorrentes

Antes de implementar:

- Verificar branches existentes.
- Verificar PRs abertas e fechadas relacionadas.
- Verificar commits recentes e alterações ainda não integradas.
- Identificar arquivos e migrations compartilhados com outros trabalhos.
- Identificar testes em desenvolvimento em conversas ou branches paralelas.

Não sobrescrever, duplicar ou incorporar alterações de outros trabalhos sem autorização. Não assumir que uma branch antiga contém trabalho não integrado: verificar o estado real e sua relação com a main.

**Entrega da Fase 0:** diagnóstico com arquivos, serviços, migrations, regras existentes, lacunas, dependências, riscos e decisões pendentes. Nenhuma migration ou alteração de entidade deve ser criada antes desse diagnóstico.

# 4. Contrato financeiro e invariantes

Esta seção é bloqueante. Antes da implementação, documentar as regras efetivamente utilizadas pelo LedgerFlow. Não criar convenções contábeis independentes.

## 4.1. Determinismo

Para os mesmos registros financeiros originais, eventos aplicáveis, preços, câmbios, regras, parâmetros e versão do algoritmo, o resultado deverá ser idêntico, independentemente da ordem de leitura dos registros ou da execução do processamento.

## 4.2. Reconciliação de quantidade

A quantidade final deverá ser explicável a partir de:

- Quantidade inicial.
- Compras e vendas.
- Bonificações.
- Subscrições.
- Desdobramentos e grupamentos.
- Amortizações em ativos, quando aplicável.
- Outros eventos que alterem quantidade.

Respeitar a natureza e as regras específicas de cada instrumento. Não assumir que todos os eventos são aditivos simples.

## 4.3. Reconciliação de custo

O custo deverá ser reconciliável com compras, custos atribuíveis, consumo de lotes, vendas, amortizações, bonificações e eventos corporativos, respeitando a metodologia vigente.

Não misturar custo contábil, valor de mercado e fluxo de caixa.

## 4.4. Reconciliação de P&L

Diferenciar:

- P&L realizado.
- P&L não realizado.
- Rendimentos recebidos.
- Devolução de principal.
- Variação de preço.
- Variação cambial.

Não contabilizar devolução de principal como rendimento integral. Não misturar fluxos financeiros com variação de preço ao calcular rentabilidade.

## 4.5. Reconciliação de caixa

O caixa deverá refletir os movimentos financeiros registrados no ledger. Todo recebimento ou desembolso relacionado a uma posição deverá ser reconciliável com os lançamentos correspondentes. Snapshots não deverão gerar lançamentos de caixa.

# 5. Políticas de datas e reconhecimento

Não utilizar uma única data universal para todas as movimentações.

Documentar a política aplicável para:

- Data de negociação.
- Data de liquidação.
- Data de registro.
- Data-com.
- Data-ex.
- Data de pagamento.
- Data de vencimento.
- Data efetiva de evento corporativo.
- Data de referência do preço.
- Data-base cambial.

A posição histórica deverá utilizar a data efetiva determinada pela regra aplicável. Diferenciar data de referência, momento do cálculo e momento do registro.

Timezone financeiro padrão: `America/Sao_Paulo`.

Separar calendário de processamento e calendário de negociação. Definir o tratamento de finais de semana, feriados, dias sem negociação e datas sem publicação de cotação.

# 6. Snapshot diário de posições

Reutilizar e evoluir a tabela existente `portfolio_position_snapshots` por migrations incrementais.

Granularidade:

`portfolio_id + instrument_id + reference_date`

Deverá existir apenas uma projeção corrente por combinação.

Preservar os campos existentes:

- `id`
- `portfolio_id`
- `instrument_id`
- `reference_date`
- `quantity`
- `average_cost`
- `cost_basis`
- `closing_price`
- `market_value`
- `realized_pnl`
- `unrealized_pnl`
- `currency`
- `calculation_version`
- `calculated_at`

## 6.1. Fluxos financeiros diários

Adicionar, se ainda não existirem:

- `purchase_amount`
- `sale_amount`
- `cash_distributions_received_amount`

Usar precisão decimal compatível com os demais valores financeiros.

### purchase_amount

Consolidar compras efetivamente reconhecidas na data. Documentar se o valor representa bruto, líquido ou desembolso financeiro. Preservar separadamente, quando disponíveis:

- Valor bruto da operação.
- Taxas e despesas.
- Impostos.
- Valor líquido financeiro.
- Custo incorporado à posição.

### sale_amount

Aplicar a mesma disciplina. Não confundir valor de venda com P&L realizado.

### cash_distributions_received_amount

Consolidar recebimentos financeiros efetivamente reconhecidos:

- Juros.
- Cupons.
- Amortizações.
- Dividendos.
- JCP.
- Outros proventos.

Não incluir bonificações em ações, desdobramentos ou grupamentos. Separar devolução de principal e rendimento sempre que a natureza da operação permitir.

Os campos representam fluxos do dia, não acumulados históricos. Sem movimentação, armazenar zero, não NULL.

## 6.2. Regras adicionais

- Posições sem movimentação devem continuar gerando snapshots.
- Posições encerradas devem preservar histórico.
- Posições reabertas devem ser tratadas corretamente.
- Compras e vendas na mesma data devem respeitar a política temporal definida.
- Operações a descoberto devem respeitar as regras existentes.
- Moedas diferentes não podem ser somadas diretamente.
- Ausência de cotação nunca significa preço zero.
- Valores originais devem permanecer reconciliáveis.

# 7. Eventos corporativos

Integrar os snapshots aos mecanismos existentes, sem duplicar regras.

Considerar:

- Dividendos.
- JCP.
- Bonificações em ações.
- Bonificações em dinheiro.
- Subscrições e direitos.
- Desdobramentos.
- Grupamentos.
- Reduções de capital.
- Outros eventos que alterem quantidade ou custo.

Preservar data de reconhecimento, data de efeito, quantidade anterior e posterior, efeito no custo, efeito no caixa, impostos quando aplicáveis, instrumento de origem e evidências.

Eventos corporativos não devem ser artificialmente classificados como compras ou vendas.

Uma alteração ou correção de evento deverá identificar todas as carteiras e posições afetadas.

# 8. Versionamento imutável

Criar ou evoluir uma estrutura como `portfolio_position_snapshot_versions`, preservando cada versão calculada.

Campos mínimos:

- `id`
- `portfolio_id`
- `instrument_id`
- `reference_date`
- `version_number`
- `snapshot_type`
- `quantity`
- `average_cost`
- `cost_basis`
- `closing_price`
- `market_value`
- `realized_pnl`
- `unrealized_pnl`
- `purchase_amount`
- `sale_amount`
- `cash_distributions_received_amount`
- `currency`
- `calculation_version`
- `recalculation_run_id`
- `calculated_at`
- `recorded_at`
- `supersedes_version_id`
- `source_data_reference`

Tipos:

- `ORIGINAL`
- `RESTATED`

Regras:

1. A primeira versão será preservada como original.
2. Reconstruções criarão novas versões.
3. Versões anteriores nunca serão sobrescritas.
4. A cadeia de versões deverá ser rastreável.
5. A versão corrente deverá ser identificável.
6. Execuções sem mudança efetiva de fontes ou regras não deverão criar versões artificiais.
7. Preservar preço, câmbio, parâmetros e versão do algoritmo originalmente utilizados.
8. Registrar a versão anterior substituída.
9. Diferenciar `reference_date`, `calculated_at` e `recorded_at`.

## 8.1. Publicação atômica

A criação da nova versão e a atualização da projeção corrente deverão ocorrer em uma única transação lógica de publicação.

Não permitir:

- Versão histórica nova publicada com projeção corrente antiga.
- Projeção corrente atualizada sem versão histórica correspondente.
- Duas reconstruções concorrentes publicando resultados conflitantes.
- Falha parcial deixando histórico inconsistente.

Implementar constraints e controle de concorrência adequados. Documentar a estratégia antes da implementação.

# 9. Registro de reconstruções

Criar ou evoluir `portfolio_snapshot_recalculation_runs`.

Campos mínimos:

- `id`
- `owner_id`
- `portfolio_id`, quando aplicável
- `reference_date_from`
- `reference_date_to`
- `reason`
- `trigger_type`
- `status`
- `started_at`
- `completed_at`
- `requested_by`
- `affected_positions_count`
- `created_versions_count`
- `error_details`
- `calculation_version`

Motivos possíveis: correção de transação, cancelamento, inclusão retroativa, correção de preço, correção cambial, evento corporativo, alteração de regra ou reconstrução administrativa.

Estados: `PENDING`, `RUNNING`, `COMPLETED`, `FAILED`.

Cada execução deverá registrar solicitante, motivo, carteiras afetadas, posições reconstruídas, versões criadas, dados de origem utilizados e erros ocorridos.

# 10. Reconstrução histórica determinística

Criar um serviço reutilizável. A reconstrução deverá partir dos registros financeiros originais, regras aplicáveis e dados de avaliação preservados. O snapshot anterior não poderá ser a única fonte de verdade.

## 10.1. Ordenação

Definir ordenação determinística considerando data efetiva, data/hora quando disponível, prioridade de aplicação definida pela regra financeira e identificador estável como critério técnico final.

Não utilizar a ordem de leitura do banco como critério de negócio.

## 10.2. Dependências

Uma correção retroativa deverá identificar o conjunto de posições e datas dependentes.

Exemplos:

- Alteração de compra pode afetar custo e vendas posteriores.
- Alteração de venda pode afetar consumo de lotes e P&L.
- Alteração de evento corporativo pode afetar várias carteiras.
- Correção de preço pode afetar avaliação sem alterar movimentações.
- Correção cambial pode afetar apenas avaliações dependentes daquela cotação.

Implementar invalidação e propagação de dependências. Não reconstruir todo o histórico indiscriminadamente, mas não limitar o processamento à data diretamente alterada quando houver efeitos posteriores.

## 10.3. Watermark das fontes

Cada reconstrução deverá registrar a versão ou referência temporal dos dados originais utilizados.

Se os dados de origem forem alterados durante o processamento, detectar a divergência e cancelar a publicação, revalidar as entradas ou solicitar nova execução.

Não publicar resultados baseados em combinação inconsistente de versões das fontes.

# 11. Proveniência e qualidade

Preservar:

- Fonte do preço.
- Data/hora de obtenção.
- Data de referência da cotação.
- Preço efetivamente utilizado.
- Fonte cambial.
- Taxa cambial efetivamente utilizada.
- Data da cotação cambial.
- Transações consideradas.
- Eventos corporativos considerados.
- Regras de avaliação.
- Versão do algoritmo.
- Parâmetros de cálculo.
- Identificação da execução.

Utilizar relações estruturadas e referências imutáveis. JSON de auditoria pode complementar, mas não substituir relacionamentos necessários à auditoria e reconciliação.

## 11.1. Qualidade dos snapshots

Criar ou reutilizar mecanismo explícito de qualidade.

Estados sugeridos:

- `COMPLETE`: dados necessários disponíveis e validados.
- `PARTIAL`: resultado calculado com informações incompletas.
- `PENDING`: aguardando dados necessários.
- `FAILED`: cálculo não concluído.
- `STALE`: resultado publicado, mas desatualizado em relação às fontes.

Definir regras de transição e significado de cada estado. Snapshot parcial não poderá ser apresentado como avaliação integralmente validada.

# 12. Política de preços e avaliação

Nem todos os ativos possuem preço de fechamento diário. Implementar ou reutilizar políticas de avaliação por classe de instrumento.

Considerar ações, ETFs, fundos, CDB, LCI/LCA, debêntures, títulos públicos e demais instrumentos suportados.

Diferenciar:

- Preço observado.
- Valor calculado.
- Valor estimado.
- Último preço válido carregado.

Preservar a data efetiva do valor e a metodologia utilizada.

Em finais de semana e feriados, preservar a última cotação válida quando a política permitir, identificar a data de origem e calcular a idade da cotação.

Para instrumentos sem cotação diária, utilizar metodologia apropriada já implementada. Não inventar preços ou metodologias.

# 13. Snapshot de caixa

Integrar à tabela existente `portfolio_cash_snapshots`, respeitando carteira, moeda e data.

Garantir reconciliação entre saldo inicial, entradas, saídas, compras, vendas, juros, cupons, amortizações, proventos, transferências e saldo final.

A reconciliação deverá respeitar a política de reconhecimento financeiro de cada lançamento.

O ledger financeiro existente continuará sendo a referência dos movimentos de caixa. Não contabilizar eventos duas vezes.

# 14. Fechamento diário

Criar serviço reutilizável. Não colocar a lógica de negócio dentro do agendador.

O mesmo serviço deverá permitir fechamento automático, execução manual autorizada, backfill histórico, reconstrução decorrente de correções e retentativas.

O fechamento deverá:

1. Identificar carteiras ativas.
2. Identificar posições existentes ou movimentações relevantes.
3. Recuperar transações aplicáveis.
4. Recuperar eventos corporativos e proventos.
5. Obter preços e valores de avaliação.
6. Obter câmbio quando necessário.
7. Calcular posições.
8. Consolidar fluxos.
9. Reconciliar lotes e caixa.
10. Gerar snapshots.
11. Avaliar completude.
12. Publicar versões atomicamente.
13. Registrar o resultado.

O processamento deverá ocorrer após a disponibilidade dos dados necessários, não apenas em horário arbitrário.

# 15. Idempotência, concorrência e recuperação

Implementar:

- Chave de idempotência.
- Identificação da execução.
- Proteção contra duplicidade.
- Coordenação de processos concorrentes.
- Transações e publicação atômica.
- Retentativas controladas.
- Recuperação após falha.
- Controle de concorrência por carteira e período.
- Verificação de alterações nas fontes.

Uma execução repetida com as mesmas entradas e regras não deverá produzir movimentações duplicadas ou versões artificiais.

Fechamento concorrente com reconstrução retroativa deverá ser coordenado. Não publicar snapshots com fontes desatualizadas em relação à execução concorrente.

# 16. Isolamento e segurança

Todos os dados deverão respeitar o proprietário das carteiras.

Aplicar as políticas de autorização e ownership já utilizadas no LedgerFlow em serviços, repositories, endpoints, execuções manuais, reconstruções e consultas de versões.

Nenhum usuário poderá consultar ou reconstruir dados de outro usuário. Não confiar exclusivamente em identificadores recebidos pela API. Reconstruções manuais deverão registrar o solicitante.

# 17. Performance e crescimento

Avaliar índices por carteira, instrumento e data, índices para intervalos, paginação, particionamento quando justificado, backfill em lotes, limites de concorrência, processamento incremental, retenção e monitoramento.

Não remover versões históricas para economizar armazenamento. Não implementar particionamento prematuramente sem análise de volume e das limitações do PostgreSQL.

# 18. Patrimônio consolidado futuro

Preparar arquitetura para futura tabela `portfolio_daily_valuation_snapshots`, que poderá consolidar:

- Valor de mercado dos ativos.
- Caixa por moeda.
- Patrimônio total.
- Valores convertidos para moeda-base.
- Exposição por classe.
- P&L realizado e não realizado.

Não implementar métricas avançadas de rentabilidade nesta etapa. Garantir que snapshots individuais tenham informações suficientes para essa evolução. Não misturar fluxo financeiro com valorização.

# 19. APIs e consultas futuras

Preparar serviços para consultas por carteira, ativo, data, intervalo, versão original, versão recalculada, moeda, tipo de movimentação e estado de completude.

Permitir comparar histórico originalmente conhecido e histórico recalculado, incluindo diferenças, motivo da reconstrução e dados utilizados.

Não implementar telas ou relatórios fora do necessário para validar esta entrega.

# 20. User stories e necessidades de negócio

As histórias abaixo representam resultados observáveis pelo usuário. O diagnóstico poderá refiná-las, mas não remover seu objetivo sem justificativa e aprovação.

## Epic A — Consultar histórico diário

**US-01 — Consultar posição histórica por carteira**  
Como investidor, quero consultar a posição de uma carteira em uma data de referência, para entender a composição e o valor dos meus investimentos naquele momento.

**Critérios de aceite**
- Dada uma carteira de minha propriedade e uma data válida, quando consultar o histórico, então o sistema retorna as posições existentes naquela data.
- O resultado apresenta quantidade, custo, preço/valor de avaliação, valor de mercado, moeda e P&L disponível.
- Posições sem movimentação na data permanecem representadas.
- Posições encerradas não são apagadas do histórico.
- Não há mistura de moedas.
- A consulta respeita ownership.

**US-02 — Consultar fluxos financeiros diários**  
Como investidor, quero identificar compras, vendas e recebimentos financeiros por ativo e data, para reconciliar a evolução da posição.

**Critérios de aceite**
- Compras e vendas são apresentadas separadamente do P&L.
- Juros, cupons, amortizações, dividendos e JCP são classificados conforme a natureza.
- Bonificações, desdobramentos e grupamentos não aparecem como recebimento financeiro.
- Os valores do dia não são acumulados com dias anteriores.
- Ausência de fluxo é representada por zero.

## Epic B — Preservar histórico e auditoria

**US-03 — Preservar a versão original**  
Como usuário, quero que o cálculo histórico originalmente registrado permaneça disponível, para saber quais informações eram conhecidas quando o snapshot foi criado.

**Critérios de aceite**
- A primeira versão é classificada como ORIGINAL.
- Uma reconstrução não altera nem exclui a versão original.
- Preços, câmbios, parâmetros e regras utilizados originalmente são rastreáveis.
- O momento de referência, cálculo e registro são diferenciados.

**US-04 — Consultar versões recalculadas**  
Como usuário, quero consultar versões posteriores do histórico, para entender correções e mudanças de metodologia.

**Critérios de aceite**
- Cada reconstrução gera versão RESTATED quando há mudança efetiva.
- Cada versão aponta para a versão anterior substituída.
- A cadeia de versões é navegável e ordenada.
- Uma reexecução idêntica não gera versão artificial.
- A versão corrente é identificável sem apagar versões anteriores.

**US-05 — Identificar o motivo da reconstrução**  
Como usuário ou operador autorizado, quero consultar o motivo, solicitante e resultado de uma reconstrução, para auditar alterações históricas.

**Critérios de aceite**
- Toda execução possui identificador, motivo, gatilho, período, solicitante e estado.
- A execução informa posições afetadas e versões criadas.
- Falhas preservam detalhes suficientes para diagnóstico.
- Apenas o proprietário ou operador autorizado pode consultar os registros aplicáveis.

## Epic C — Integridade e qualidade financeira

**US-06 — Reconciliar posição, lotes e caixa**  
Como usuário, quero que posições, lotes, transações e caixa sejam consistentes, para confiar no histórico financeiro.

**Critérios de aceite**
- Quantidade final é explicável pelas movimentações e eventos aplicáveis.
- Custo é reconciliável com os lotes e alocações.
- P&L respeita a metodologia existente.
- Fluxos por ativo são reconciliáveis com o ledger de caixa.
- Não há dupla contabilização.
- Divergências impedem classificação como COMPLETE.

**US-07 — Identificar dados incompletos ou desatualizados**  
Como usuário, quero saber quando um snapshot utiliza dados incompletos ou preços defasados, para não interpretar uma avaliação parcial como definitiva.

**Critérios de aceite**
- Ausência de preço ou câmbio não é convertida em zero.
- Snapshot registra estado de completude.
- Cotação carregada preserva data de origem e idade.
- Resultado parcial ou pendente é explicitamente identificado.
- Mercado fechado é distinguido de falha de obtenção de dados.

## Epic D — Fechamento e reconstrução

**US-08 — Executar fechamento diário**  
Como sistema, quero executar fechamento diário de forma reutilizável, para manter histórico atualizado sem duplicar regras de negócio.

**Critérios de aceite**
- Agendamento e execução manual utilizam o mesmo serviço.
- O processamento considera carteiras, posições, transações, eventos, preços e câmbio aplicáveis.
- Execuções repetidas são idempotentes.
- Falhas podem ser retentadas.
- Nenhuma publicação parcial inconsistente é permitida.

**US-09 — Reconstruir histórico após correção retroativa**  
Como usuário autorizado, quero que correções de transações, preços, câmbio ou eventos corporativos atualizem as datas e posições dependentes, para manter o histórico correto.

**Critérios de aceite**
- O sistema identifica todas as posições e datas dependentes.
- A reconstrução parte dos registros originais e regras aplicáveis.
- O conjunto de fontes utilizado é identificado.
- Mudanças concorrentes nas fontes são detectadas.
- A nova versão é publicada atomicamente.
- Versões anteriores permanecem imutáveis.

**US-10 — Isolar dados por proprietário**  
Como usuário, quero que somente meus dados sejam consultáveis e reconstruíveis por mim, para preservar privacidade e integridade.

**Critérios de aceite**
- Consultas de outro proprietário são recusadas.
- Reconstruções de carteira alheia são recusadas.
- Ownership é validado nos serviços e repositories.
- IDs fornecidos pelo cliente não substituem autorização.

# 21. Testes obrigatórios

Utilizar PostgreSQL real por Testcontainers nos testes de integração. Preservar e ampliar os testes existentes.

## 21.1. Testes funcionais

1. Criação de snapshot diário.
2. Snapshots em dias consecutivos sem movimentação.
3. Compra refletida em quantidade, custo e fluxo.
4. Venda refletida em quantidade, custo, P&L e fluxo.
5. Juros e cupons.
6. Amortizações.
7. Dividendos.
8. JCP.
9. Bonificações em ações.
10. Desdobramentos.
11. Grupamentos.
12. Múltiplas movimentações na mesma data.
13. Execuções repetidas sem duplicidade.
14. Posição sem movimentação.
15. Moedas diferentes.
16. Ausência de preço.
17. Criação da versão original.
18. Reconstrução recalculada.
19. Imutabilidade da versão original.
20. Reconstruções sucessivas.
21. Idempotência de reconstrução.
22. Correção retroativa.
23. Falha sem publicação parcial.
24. Reconciliação entre posição, lotes e caixa.
25. Isolamento entre usuários.
26. Execução manual e agendada usando o mesmo serviço.

## 21.2. Testes adicionais

27. Compra com taxas e despesas.
28. Venda com taxas e impostos.
29. Compra e venda na mesma data.
30. Operações com horários diferentes.
31. Liquidação posterior à negociação.
32. Dividendos com datas ex e de pagamento distintas.
33. JCP com tributação.
34. Amortização parcial e integral.
35. Cupom sem redução indevida do principal.
36. Correção de preço sem alteração de transações.
37. Correção cambial com impacto seletivo.
38. Alteração de regra de cálculo entre versões.
39. Duas reconstruções simultâneas.
40. Fechamento concorrente com correção retroativa.
41. Falha durante publicação de múltiplos snapshots.
42. Retentativa após timeout.
43. Cotação defasada.
44. Câmbio ausente.
45. Posição encerrada e posteriormente reaberta.
46. Evento corporativo afetando múltiplas carteiras.
47. Reconstrução sem alteração das fontes.
48. Reexecução após atualização da versão do algoritmo.

## 21.3. Testes de invariantes

- Quantidade final explicável pelas movimentações.
- Custo reconciliável com os lotes.
- P&L reconciliável conforme metodologia vigente.
- Recebimentos sem duplicidade.
- Caixa reconciliável com o ledger.
- Reconstrução determinística.
- Imutabilidade histórica.
- Independência da ordem de leitura dos registros.
- Ausência de mistura de moedas.
- Ausência de publicação parcial.
- Isolamento entre proprietários.

# 22. Plano de implementação e gates

## Fase 0 — Diagnóstico e contratos

- Inspecionar main, branches, PRs, migrations, serviços e testes.
- Mapear fontes de verdade.
- Documentar políticas de reconhecimento.
- Definir invariantes financeiras.
- Identificar testes e trabalhos concorrentes.
- Apresentar decisões arquiteturais e ambiguidades.

**Gate:** nenhuma mudança estrutural antes da conclusão e apresentação do diagnóstico.

## Fase 1 — Persistência e versionamento

- Evoluir tabelas existentes.
- Criar estrutura de versões imutáveis.
- Implementar proveniência.
- Implementar controle da versão corrente.
- Garantir publicação atômica.
- Criar migrations incrementais.

**Gate:** demonstrar criação e preservação de versões sem perda histórica.

## Fase 2 — Motor de reconstrução

- Implementar reconstrução determinística.
- Integrar transações e lotes.
- Integrar eventos corporativos.
- Implementar dependências e invalidação.
- Implementar idempotência.

**Gate:** demonstrar reconstrução integral de posição a partir dos registros originais.

## Fase 3 — Fluxos e caixa

- Consolidar compras e vendas.
- Consolidar rendimentos.
- Tratar amortizações.
- Reconciliar posições e caixa.
- Validar precisão e moedas.

**Gate:** apresentar evidências de reconciliação.

## Fase 4 — Fechamento diário

- Implementar serviço reutilizável.
- Implementar agendamento.
- Implementar execução manual.
- Implementar backfill.
- Implementar coordenação de concorrência.
- Implementar recuperação.

**Gate:** demonstrar execução repetida e recuperação após falha.

## Fase 5 — Qualidade e consultas

- Implementar estados de completude.
- Implementar auditoria.
- Implementar consultas históricas.
- Implementar comparação de versões.
- Implementar observabilidade.
- Validar performance.

**Gate:** demonstrar consulta e comparação entre histórico original e recalculado.

Cada fase deverá ter testes próprios. Entregas podem ser separadas em PRs menores quando isso reduzir risco e facilitar revisão, sempre mantendo a branch de implementação e o histórico de dependências claros.

# 23. Prompt operacional para o agente de desenvolvimento

Você está implementando o escopo de Histórico Diário de Posições, Fluxos Financeiros e Versionamento Histórico do LedgerFlow.

Atue simultaneamente com as disciplinas de:
- Análise de negócios: preserve objetivos, regras, atores, jornadas e impactos.
- Engenharia de requisitos: transforme necessidades em comportamentos verificáveis.
- Engenharia de prompts: siga instruções explícitas, não invente contexto ausente e produza entregas estruturadas.
- Engenharia de software: respeite arquitetura, domínio, segurança, persistência e testes.
- QA: valide critérios de aceite, regressão, invariantes e cenários negativos.

Regras obrigatórias:

1. Leia este documento integralmente antes de alterar código.
2. Comece pela Fase 0 e apresente diagnóstico da main.
3. Inspecione branches e PRs relacionadas antes de decidir o desenho.
4. Não duplique serviços, entidades, regras, migrations ou testes.
5. Não invente regras financeiras. Quando a implementação não esclarecer uma regra, apresente a lacuna e peça decisão.
6. Não use snapshots como fonte primária para reconstrução.
7. Não sobrescreva registros ou versões históricas.
8. Não publique resultados parciais.
9. Valide ownership em todos os fluxos.
10. Use PostgreSQL real por Testcontainers nos testes de integração.
11. Execute testes focados após cada mudança e regressão pertinente antes de concluir.
12. Registre arquivos, migrations, decisões, testes, resultados e limitações.
13. Trabalhe somente na branch `feat/daily-position-history-versioning`, criada a partir da main atual.
14. Não faça merge.
15. Não realize deploy ou alteração de produção.
16. Não altere arquivos não relacionados.
17. Não encerre uma fase sem cumprir seu gate.

Formato obrigatório para o diagnóstico:

- Estado atual por tabela/entidade.
- Estado atual por serviço.
- Fontes de verdade por tipo de dado.
- Políticas de data e reconhecimento encontradas.
- Fluxos de correção e reconstrução existentes.
- Testes e branches concorrentes.
- Lacunas e riscos.
- Decisões que podem ser tomadas com evidência.
- Decisões que dependem de aprovação.
- Plano incremental de implementação.

Formato obrigatório por história:

- Identificador e objetivo.
- Atores e pré-condições.
- Fluxo principal.
- Fluxos alternativos e erros.
- Regras de negócio.
- Critérios de aceite testáveis.
- Impacto em dados e auditoria.
- Testes relacionados.

Não declare uma funcionalidade concluída apenas porque o código compila. Conclusão exige comportamento demonstrado e critérios de aceite verificados.

# 24. Critérios gerais de aceite da entrega

A implementação somente será considerada concluída quando:

1. Snapshots diários estiverem efetivamente persistidos.
2. Snapshots existentes tiverem sido reutilizados corretamente.
3. Compras, vendas e recebimentos estiverem consolidados.
4. Posições sem movimentação mantiverem histórico.
5. Eventos corporativos forem refletidos corretamente.
6. Lotes e posições forem reconciliáveis.
7. Snapshots originais forem imutáveis.
8. Reconstruções gerarem versões rastreáveis.
9. Publicação for atômica.
10. Reconstrução for determinística e idempotente.
11. Correções retroativas propagarem dependências corretamente.
12. Caixa e posições forem reconciliáveis.
13. Proveniência estiver preservada.
14. Qualidade dos snapshots estiver explícita.
15. Concorrência e recuperação estiverem testadas.
16. Isolamento entre usuários estiver garantido.
17. Testes de integração e regressão passarem.
18. Nenhuma funcionalidade existente tiver sido removida ou duplicada.
19. Nenhuma alteração de produção tiver sido realizada.
20. Todas as histórias e critérios de aceite aplicáveis estiverem demonstrados.

# 25. Git, branch e segurança de execução

1. Utilizar exclusivamente `main` como base inicial.
2. Não trabalhar diretamente na `main`.
3. Verificar alterações e trabalhos concorrentes antes de implementar.
4. Utilizar a branch exclusiva `feat/daily-position-history-versioning`.
5. Criar PR separada ao concluir a entrega ou fase acordada.
6. Não realizar merge sem autorização explícita.
7. Não realizar deploy em produção.
8. Não modificar serviços ou configurações de produção.
9. Utilizar migrations Liquibase incrementais.
10. Preservar dados financeiros existentes.
11. Não remover histórico.
12. Não sobrescrever alterações de outras branches.
13. Executar testes backend e frontend pertinentes.
14. Não incorporar mudanças de outros trabalhos sem autorização.
15. Registrar decisões arquiteturais relevantes.

NeonDB deverá ser utilizado no ambiente de desenvolvimento, respeitando isolamento e configurações existentes. Não aplicar migrations manualmente em ambiente de produção.

# 26. Entrega final obrigatória

Ao concluir, apresentar:

**Análise de negócios e requisitos**
- Histórias implementadas.
- Critérios de aceite atendidos.
- Regras de negócio descobertas.
- Decisões e pendências.

**Arquitetura**
- Serviços reutilizados.
- Serviços novos.
- Entidades alteradas.
- Relacionamentos criados.
- Decisões arquiteturais.

**Banco de dados**
- Migrations criadas.
- Campos adicionados.
- Constraints e índices.
- Estratégia de versionamento.

**Implementação**
- Arquivos criados.
- Arquivos modificados.
- Funcionalidades e integrações.

**Testes**
- Testes executados.
- Quantidade e resultados.
- Cobertura dos cenários financeiros.
- Evidências de reconciliação.
- Limitações identificadas.

**GitHub**
- Branch.
- Commits.
- PR.
- Estado da revisão.

**Segurança**
- Confirmação de isolamento entre usuários.
- Confirmação de ausência de alterações em produção.
- Confirmação de preservação dos dados existentes.

# 27. Diretriz final

O LedgerFlow deverá tratar o histórico diário como uma camada financeira auditável, não como uma simples tabela de cache.

A arquitetura precisa permitir responder com precisão:

- Qual era a posição de uma carteira em qualquer data?
- Qual era o custo de aquisição naquela data?
- Quais operações produziram aquele resultado?
- Quais preços e câmbios foram utilizados?
- Qual era a informação disponível quando o cálculo foi originalmente realizado?
- O que mudou depois?
- Por que o histórico foi reconstruído?
- Quais carteiras e ativos foram afetados?
- Qual versão está atualmente publicada?
- Os valores estão integralmente reconciliados?

**Prioridade absoluta: integridade financeira, determinismo, imutabilidade, proveniência e reconciliação.**

Não simplificar essas propriedades para acelerar a entrega. Quando uma decisão depender de funcionalidades existentes, inspecionar a implementação, documentar a regra encontrada e preservar a compatibilidade. Quando houver ambiguidade real, apresentar a decisão e solicitar aprovação antes de codificar.

**Resultado esperado:** mecanismo de histórico financeiro confiável, reproduzível e escalável, capaz de sustentar a futura evolução patrimonial consolidada do LedgerFlow sem comprometer a integridade dos registros originais.

---

# 17. Implementação do motor de reconstrução em Java

A implementação do motor de cálculo seguirá estas decisões arquiteturais obrigatórias:

1. **Java é o único núcleo de cálculo financeiro.** Reconstrução de quantidade, custo, P&L, fluxos e valuation será executada em Java com `BigDecimal`. SQL/PostgreSQL será utilizado para persistência, integridade, consultas e carregamento de dados; não será utilizado para esconder regras financeiras em agregações ou funções SQL.
2. **A reconstrução histórica parte dos registros de origem.** Transações confirmadas, alocações de lotes, eventos de fundos, pagamentos de renda fixa e eventos corporativos serão adaptados para fatos normalizados. `PortfolioPosition` e snapshots anteriores não serão a fonte de verdade da reconstrução.
3. **Separação entre adaptadores e motor.** Adaptadores de repositório carregarão fatos originais, revisões, identificadores e proveniência e os converterão em movimentos normalizados. O motor puro Java aplicará os deltas e produzirá resultados; não terá dependência de JPA, JDBC ou estado mutável de entidades persistidas.
4. **Datas efetivas são resolvidas por tipo de evento.** A data de reconhecimento da posição não será presumida igual à data de liquidação do caixa. Transações, fundos, títulos e eventos corporativos terão adaptadores com políticas explícitas e testadas. Datas de registro, ex, pagamento, negociação e liquidação serão preservadas como proveniência.
5. **PU não significa necessariamente cotação.** PU de juros, cupom, amortização ou provento será tratado como fluxo/rendimento ou devolução de principal conforme o evento de origem. Somente uma observação de preço de mercado validada poderá alimentar preço de fechamento e valor de mercado.
6. **Sem preço válido, sem valuation inventado.** Preço, valor de mercado e P&L não realizado permanecerão ausentes quando não houver cotação elegível. Cotação carregada de data anterior poderá ser exibida com proveniência, mas a qualidade não será marcada como completa até existir política de frescor de preços.
7. **Moedas permanecem separadas.** O motor não somará instrumentos em moedas diferentes nem criará conversão cambial sem uma fonte e uma política de FX aprovadas. A avaliação será nativa por instrumento até a implementação de FX.
8. **Paralelismo por carteira, replay sequencial dentro da carteira.** Um orquestrador poderá executar carteiras independentes em paralelo com limite de concorrência. Eventos de uma mesma carteira serão ordenados por data efetiva, prioridade de domínio explícita e identificador estável. Não haverá mutação concorrente do estado da mesma carteira.
9. **Estruturas de dados proporcionais ao escopo.** `ArrayList` será usada para o fluxo sequencial de eventos já carregado de uma carteira; `HashMap` para o estado por instrumento; coleções não serão carregadas globalmente para todas as carteiras. Resultados diários serão enviados a um consumidor/batch para evitar acumular todo o histórico calculado em memória.
10. **Determinismo e idempotência.** Para as mesmas fontes, revisões, preços, parâmetros e versão do algoritmo, a saída deverá ser idêntica. IDs duplicados no lote de entrada serão rejeitados; fingerprints e watermarks serão verificados antes da publicação.
11. **Precisão.** Cálculos usarão `BigDecimal`, sem conversão para `double`/ `float`. Arredondamento será aplicado apenas nos limites definidos por operação, instrumento e persistência.
12. **Caixa existente será reutilizado.** O motor de posições não criará um segundo ledger nem recalculará o caixa de forma independente. O histórico diário de caixa continuará sendo derivado do `PortfolioCashLedgerService`.

A primeira implementação do núcleo Java foi adicionada em `com.bracco.ledgerflow.portfolio.history`:

- `HistoricalPositionMovement`: fato financeiro normalizado, com deltas assinados e fluxos separados.
- `HistoricalPriceObservation`: cotação de mercado com proveniência, distinta de PU de evento.
- `HistoricalPositionEngine`: replay determinístico, por carteira, em sequência cronológica, com estado por instrumento e emissão diária por consumidor.
- `DailyPositionSnapshot`: resultado imutável do cálculo diário.

Esta primeira etapa é somente o núcleo puro de reconstrução. Os adaptadores de dados reais, a integração com os serviços de preços, a orquestração concorrente, a publicação versionada e a geração/backfill diário serão implementados e testados em etapas seguintes. Não considerar o pipeline de snapshots completo até essas integrações existirem.

# 18. Primeiro adaptador de transações

O primeiro adaptador de origem foi implementado em `HistoricalPositionSourceRepository` com estas regras:

- Somente transações `CONFIRMED` do proprietário e da carteira solicitados entram no replay.
- A data efetiva da posição é `trade_date`, consistente com a ordenação usada pelo fluxo existente de correção/reprocessamento de transações. `settlement_date` continua pertencendo ao ledger de caixa, não ao reconhecimento da posição.
- Operações do mesmo dia preservam a ordem de `created_at` e, em empate, o UUID estável. O motor aplica ainda a prioridade de domínio explícita do evento.
- O adaptador consulta as alocações imutáveis de lotes na revisão de cálculo mais recente: vendas carregam custo de lotes long removido; compras que cobrem posições short carregam os proventos alocados dos lotes short; vendas que abrem short carregam o custo original do lote short de abertura ainda ativo.
- O motor executa as regras long/short em Java, usando os fatos de alocação como entrada. Não usa custo médio da projeção atual para estimar custo histórico.
- A consulta inclui operações anteriores ao início do intervalo solicitado até a data final, pois são necessárias para formar o saldo inicial da reconstrução parcial.
- O adaptador é somente leitura e filtra proprietário/carteira; não altera lotes, transações ou alocações.

Foi adicionado teste de integração PostgreSQL para validar a consulta, incluindo revisão de alocação, lote short supersedido, transação cancelada e isolamento de carteira. A integração ainda precisa passar no CI antes de ser considerada validada.

# 19. Adaptadores históricos de eventos financeiros

Os adaptadores de eventos convertem fatos persistidos em movimentos normalizados; não recalculam PU, imposto ou elegibilidade já registrados:

- **Fundos:** a elegibilidade vem da alocação por carteira/lote calculada na data de registro. O efeito de amortização no custo e o recebimento de juros/principal são reconhecidos na data de pagamento. Juros, principal amortizado e custo reduzido permanecem componentes distintos. Crédito de come-cotas não é tratado como distribuição externa de caixa.
- **Títulos de renda fixa:** o evento é reconhecido na data de pagamento. A variação de quantidade e custo vem dos valores antes/depois persistidos por carteira. Cupom reinvestido aumenta o custo e não é classificado como caixa recebido; cupom pago é renda; amortização/vencimento devolve principal; perda realizada permanece separada. PU de cupom nunca é preço de mercado.
- **Ações listadas:** efeitos sobre quantidade/custo são reconhecidos na data ex. Dividendos, JCP, bônus em dinheiro e redução de capital geram movimentos de caixa na data de pagamento. Ações bonificadas, splits e grupamentos alteram quantidade sem inventar alteração de custo. Direitos de subscrição não são somados à posição do ativo subjacente; exercício efetivo é refletido pela transação de investimento resultante.
- **Tributos:** os movimentos de distribuição preservam valores brutos. IR/IOF e retenções continuam separados no ledger de caixa e nos registros fiscais, evitando reduzir a renda bruta duas vezes.
- **Ordenação:** ações corporativas têm precedência sobre operações de mercado no mesmo dia ex; eventos de renda fixa/fundos precedem compras/vendas no dia de pagamento. Dentro de cada fonte, timestamp de gravação e identificador estável desempata. Essa ordem é explícita e testada, não depende da ordem de retorno do banco.
- **Escopo:** todas as consultas filtram proprietário e carteira. Os adaptadores são somente leitura e não alteram lotes, transações, eventos ou ledger de caixa.

# 20. Reconstrução por carteira, saldos legados e preços

- Saldos anteriores ao ledger de transações são semeados pelos lotes-raiz `LEGACY_OPENING` (`baseline_lot_id IS NULL`). Cópias de baseline geradas por reprocessamento não podem ser somadas novamente.
- A reconstrução é isolada por carteira e executada sob uma visão consistente `REPEATABLE_READ`. O chamador pode paralelizar carteiras com limite explícito de concorrência; uma carteira não compartilha estado mutável com outra.
- A primeira orquestração Java combina lotes legados, transações confirmadas, eventos de fundos, eventos de renda fixa e ações corporativas; carrega observações de preço separadamente e entrega cada snapshot diário a um consumidor sequencial.
- Preços oficiais/licenciados vêm de `instrument_prices` ativos e preços pessoais de `user_instrument_prices` não supersedidos do proprietário. A política é aplicada em cada data histórica segundo o contrato existente: `PREFER_PERSONAL` escolhe preço pessoal elegível antes do oficial, mesmo quando o oficial é mais recente; `OFFICIAL_ONLY` e `PERSONAL_ONLY` respeitam seus escopos.
- Cada observação mantém ID, moeda, origem/tipo, timestamp efetivo e timestamp de gravação. Preço carregado de dia anterior pode ser exibido, mas deixa a qualidade como PARTIAL até uma política de frescor ser aprovada. Sem observação válida, preço e valor de mercado ficam nulos.
- Conversão cambial não é inventada: até existir uma fonte histórica de FX e política de conversão, cada posição permanece em sua moeda nativa e não se publica agregado multi-moeda como se fosse BRL.
- A reconstrução lê as fontes em `REPEATABLE_READ`; a saída é armazenada em lotes de até 100 snapshots em uma tabela de staging, cada lote em transação independente, com progresso atualizado por lote. Depois de reconstruir com sucesso, a promoção de todos os snapshots, versões imutáveis, projeções atuais e conclusão do run ocorre em uma única transação, paginada para limitar memória. Se a reconstrução ou promoção falhar, nenhum snapshot parcial fica visível. A versão imutável preserva fingerprint encadeado dos eventos de origem, último evento, contagem de eventos e proveniência do preço.



# 21. Processamento manual e consulta de snapshots

- A área **Historical snapshots** permite selecionar carteira, data final, executar preflight e iniciar manualmente a geração. Não existe agendamento automático nesta fase.
- O preflight é executado no backend e identifica a primeira data de posição por ativo, a quantidade de eventos e observações de preço, dias úteis candidatos sem cotação exata, dias com preço anterior carregável e dias sem preço anterior. Preços carregados em dias úteis não verificados recebem qualidade `CARRIED_FORWARD`, não `STALE`, para evitar classificar feriados como falhas de cotação.
- Sábados e domingos são excluídos da lista de candidatos de negociação. Ainda não existe calendário oficial por bolsa/país no domínio; por isso, dias úteis sem cotação são apresentados como **não verificados**, nunca afirmados como pregões ausentes. O usuário precisa reconhecer explicitamente esse aviso antes do processamento. A integração de calendários oficiais é uma pendência, especialmente para feriados locais e mercados estrangeiros.
- Snapshot com preço carregado em dia útil ainda não verificado pelo calendário recebe `CARRIED_FORWARD`; snapshot sem preço válido é `PARTIAL`; cotação exata ou preço carregado em fim de semana mantém qualidade `COMPLETE`. `STALE` fica reservado para dias confirmados como pregão com cotação ausente/antiga, depois da integração de calendário. Feriados ainda não podem ser classificados automaticamente.
- A tela consulta snapshots por intervalo, apresenta quantidade, custo, preço, valor de mercado e qualidade, e permite abrir a linhagem imutável de versões com origem e timestamps do preço.
- A API é owner-scoped e permite consultar snapshots, runs, versões e preflight; o processamento é assíncrono, atualiza o progresso após cada lote staged e só publica as projeções ao concluir a promoção atômica.

# 22. Invalidação por alteração de preço e reprocessamento direcionado

- A inclusão ou correção de preço pessoal invalida apenas snapshots das carteiras do proprietário que utilizou aquele preço. Inclusão/correção de preço oficial/licenciado pode invalidar snapshots de todas as carteiras que usam o ativo.
- A invalidação considera snapshots já publicados do ativo com data igual ou posterior à data efetiva/referência do preço. A data inicial armazenada é a primeira data de snapshot realmente afetada; se houver várias alterações pendentes, prevalece a menor data inicial.
- Correções oficiais/licenciadas não invalidam snapshots cuja versão atual selecionou preço pessoal; alterações pessoais são restritas ao proprietário e podem substituir a cotação oficial preferida. A verificação também considera lotes já staged de runs em andamento, para registrar mudanças ocorridas durante a reconstrução.
- A tela apresenta, ao lado do ativo na lista de pendências, a ação **Reprocessar desde DD/MM/AAAA**. O usuário informa/seleciona a data final atual; o backend reconstitui somente o ativo afetado desde a data inicial, preservando os fatos anteriores necessários para reconstruir saldo e custo.
- O reprocessamento usa o motivo de alteração de preço, cria versões `RESTATED` ligadas à versão anterior, mantém o histórico append-only e limpa a pendência somente após conclusão do run. Nenhum reprocessamento automático ocorre nesta fase.
- O preflight também é exigido no reprocessamento direcionado. Enquanto o calendário oficial não estiver disponível, os dias úteis sem cotação continuam explicitamente não verificados e exigem confirmação.

# 23. Fingerprint e qualidade da proveniência

- Cada ativo mantém uma cadeia determinística de hash dos eventos históricos efetivamente aplicados, incluindo ID, revisão, data efetiva, prioridade, moeda, timestamp de gravação e valores normalizados do movimento.
- Cada snapshot combina esse fingerprint acumulado com os valores financeiros do dia e a observação de preço selecionada. Assim, uma correção de evento com mesmo saldo final ainda pode gerar nova versão quando a proveniência do evento mudou.
- A referência JSON mantém contagem e ID do último evento, fingerprint de eventos, componentes de juros/principal/outras distribuições e proveniência completa do preço.
- A qualidade não deve ser apresentada como "completa" quando faltarem preços; a tela diferencia preço ausente de preço carregado/desatualizado e informa a limitação atual de calendário.
