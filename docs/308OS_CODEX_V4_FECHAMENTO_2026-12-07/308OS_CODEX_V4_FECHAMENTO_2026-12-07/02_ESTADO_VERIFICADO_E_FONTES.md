# Diagnostico com rastreabilidade / 07-12-2026

| Evidencia | Estado verificado | Fonte |
|---|---|---|
| HEAD main | `68170782525bfa6d63c66ec57ef57f343a1a3266` | https://github.com/brunosousa6/308OS/commit/68170782525bfa6d63c66ec57ef57f343a1a3266 |
| CI Android/Python/PowerShell | **SUCCESS** no 6817078 | https://github.com/brunosousa6/308OS/actions/runs/47908096793 |
| Falha anterior de teste CAN | 1090f19 -> CI fail; corrige fixture no 6817078; CI seguinte passou | https://github.com/brunosousa6/308OS/actions/runs/47905905502 |
| Versao fonte | `0.8.0-alpha`, `versionCode=30` | https://github.com/brunosousa6/308OS/blob/6817078/android/version.properties |
| Build local documentado | Gradle 332 tasks, BUILD SUCCESSFUL; dois APKs vc30 nomeados com hash | https://github.com/brunosousa6/308OS/blob/6817078/docs/plans/v3/V3-15_FECHAMENTO_OFFLINE.md |
| Revisao de codigo V3 | 2 importantes + 1 menor corrigidos; sem revisao visual | https://github.com/brunosousa6/308OS/blob/6817078/docs/plans/v3/V3-14_R_review.md |
| 20 capturas API25 | Runner compilou; 0/20 verificadas | https://github.com/brunosousa6/308OS/blob/6817078/docs/plans/v3/V3-13_Q2.md |
| Backup primeira atualizacao vc27 -> nova | verificador por campos existe; snapshot legacy nao demonstrado no AVD | https://github.com/brunosousa6/308OS/blob/6817078/docs/plans/v3/V3-02_C1.md |
| Ponto cego CAN | velocidade repetida sem nova evidencia vence; 3s conservador | https://github.com/brunosousa6/308OS/blob/6817078/docs/plans/v3/V3-03_C2b.md |
| Fluxo de release | APK de CI nao tem mesma assinatura debug local | https://github.com/brunosousa6/308OS/blob/6817078/docs/RELEASE.md |

## Inconsistencias de documentacao ainda no HEAD

- `STATUS.md` secao superior permanece com numeros/estado antigos, enquanto o diario V3 relata a vc30 e build local.
- `SESSION_HANDOFF.md` e `V3-15_FECHAMENTO_OFFLINE.md` mencionam push bloqueado/commits locais, mas o HEAD `6817078` ja foi publicado. Registrar que eram evidencias historicas e atualizar a 'situacao atual' sem apagar o registro original.
- `CHANGELOG.md` ainda nao tem a entrada de fechamento 0.8.0-alpha. Nao inventar data de instalacao.
- O runbook vc29 continua descrevendo PREPARE com `trip_*` como condicao para instalar, impossivel na vc27. Criar roteiro V4 ou corrigir com distincao por versao; nao apagar a ficha vc29 historica.
- Parte do frontend implementado nao foi visualmente validada; nao atualizar percentual de concluido com base apenas em codigo.

## Verificacao de diferenca antes de executar

Nao presumir que este snapshot ainda e o HEAD: `git status --short`, `git log -5 --oneline`, `git remote -v`, `gh auth status` (se gh existir), `git fetch origin` **somente se o remoto e a conta estiverem corretos e nao afetar dados locais**. Se houve commits posteriores, comparar commits e reconhecer escopo ja concluido.
