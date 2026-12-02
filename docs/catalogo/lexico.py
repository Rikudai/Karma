"""Banco de palavras do Karma: cada palavra tem valor próprio, e a frase soma ou multiplica os valores.

Inspirado no Scribblenauts: um dicionário feito à mão (palavras.json), muitas formas de escrever apontando
para poucos lemas, e adjetivos (modificadores) que só valem nas categorias em que fazem sentido.

Uso, na raiz do repositório:
  python docs/catalogo/lexico.py gerar        -> asset do app, migração das palavras, PALAVRAS.md e vetores.json
  python docs/catalogo/lexico.py detectar "levar o lixo bem pesado pra fora"
  python docs/catalogo/lexico.py medir        -> confere as frases de docs/ia/gold.py

Regras de pontuação (iguais em Kotlin, `palavras/Detector.kt`, e no servidor, `private.word_range`):
  objeto        faixa própria (lixo 5..60). O primeiro objeto da frase com maior peso é o núcleo.
  verbo         faixa própria; com objeto, vale a média das duas. Verbo genérico ("fazer", "ir") é neutro.
  outro objeto  soma 30% da faixa dele, até 2.
  modificador   soma (pesado +10) ou fator (grande x1,3), só nas categorias dele; grau antes amplia, negação cancela.
  só modificador: base 5..40. Nada reconhecido: sorteio de 1 a 100.
"""
import json
import random
import re
import sys
import unicodedata
from collections import defaultdict
from pathlib import Path

AQUI = Path(__file__).parent
RAIZ = AQUI.parent.parent
FONTE = AQUI / "palavras.json"
ASSET = RAIZ / "app" / "src" / "main" / "assets" / "palavras.json"
MIGRACAO = RAIZ / "supabase" / "migrations" / "20261202000015_palavras.sql"
VETORES = AQUI / "vetores.json"

EXTRA = 0.3          # cada objeto além do núcleo soma 30% da faixa dele
MAX_EXTRAS = 2
SO_MODS = (5, 40)    # frase só com modificadores
SORTE = (1, 100)     # frase sem nenhuma palavra conhecida
FATOR = (0.25, 3.0)  # limites do produto dos fatores

# Ignoradas na hora de procurar erros de digitação.
VAZIAS = {"o", "a", "os", "as", "um", "uma", "de", "do", "da", "dos", "das", "no", "na", "nos", "nas", "em",
          "pra", "pro", "para", "por", "com", "e", "ao", "aos", "que", "se", "me", "te", "lhe", "meu",
          "minha", "seu", "sua", "todo", "toda", "todos", "todas", "hoje", "amanha", "agora", "depois",
          "fora", "dentro", "ate", "antes", "aqui", "esse", "essa", "isso", "este", "esta",
          "hora", "horas", "minuto", "minutos", "min", "semana", "dias"}

ARTIGOS = {"o", "a", "os", "as", "um", "uma", "uns", "umas"}

IRREGULARES = {
  "fazer": "faz faco fazem fiz fez fizemos fazendo feito feita faca facam",
  "por": "poe ponho poem pus pos pusemos pondo posto posta ponha",
  "ir": "vai vou vao fui foi fomos indo ido va",
  "trazer": "traz trago trazem trouxe trouxemos trazendo trazido traga",
  "dar": "da dou dao dei deu demos dando dado de",
  "ter": "tem tenho tem tive teve tendo tido tenha",
  "ver": "ve vejo veem vi viu vendo visto veja",
  "vir": "vem venho vim veio vindo venha",
  "ler": "le leio leem li leu lendo lido leia",
  "pedir": "pede peco pedem pedi pediu pedindo pedido peca",
  "sair": "sai saio saem sai saiu saindo saido saia",
  "descer": "desce desco descem desci desceu descendo descido desca",
  "dizer": "diz digo dizem disse dizendo dito diga",
  "repor": "repoe reponho repus repondo reposto reponha",
  "compor": "compoe componho compus compondo composto",
  "dormir": "dorme durmo dormem dormi dormiu dormindo",
  "vestir": "veste visto vestem vesti vestiu vestindo vestido",
}


def normalizar(s: str) -> str:
  s = unicodedata.normalize("NFD", s.lower())
  s = re.sub(r"[\u0300-\u036f]+", "", s)
  return re.sub(r"\s+", " ", re.sub(r"[^a-z0-9-]+", " ", s)).strip()


def arredondar(x: float) -> int:
  """Meio para cima, igual em Python, Kotlin e SQL: floor(x + 0,5)."""
  import math
  return math.floor(x + 0.5 + 1e-9)


# ---------- Flexões ----------

def conjugar(verbo: str) -> set[str]:
  """Formas comuns de um verbo, sem acento. "jogar fora" conjuga só a primeira palavra."""
  primeira, _, resto = verbo.partition(" ")
  formas = {primeira}
  if primeira in IRREGULARES:
    formas |= set(IRREGULARES[primeira].split())
  elif len(primeira) > 3 and primeira[-2:] in ("ar", "er", "ir"):
    r, t = primeira[:-2], primeira[-2]
    if t == "a":
      formas |= {r + s for s in ("a", "o", "am", "ou", "amos", "ando", "ado", "ada", "ados", "adas")}
      if r.endswith("e"):  # passear: passeia, passeio
        formas |= {r + s for s in ("ia", "io", "iam", "ie")}
      if r.endswith("c"):  # buscar: busquei; comecar (começar): comecei
        formas |= {r[:-1] + "quei", r[:-1] + "que", r + "ei", r + "e"}
      elif r.endswith("g"):  # pagar: paguei
        formas |= {r + "uei", r + "ue"}
      else:
        formas |= {r + "ei", r + "e", r + "em"}
    else:
      formas |= {r + s for s in ("e", "o", "em", "i", "ido", "ida", "endo" if t == "e" else "indo")}
      formas.add(r + ("eu" if t == "e" else "iu"))
      formas.add(r + "a")
  return {f + (" " + resto if resto else "") for f in formas}


def plural(p: str) -> set[str]:
  if p.endswith("ao"):
    return {p[:-2] + "oes", p[:-2] + "aes", p[:-1] + "os"}
  if p.endswith(("a", "e", "i", "o", "u")):
    return {p + "s"}
  if p.endswith(("r", "z")):
    return {p + "es"}
  if p.endswith("m"):
    return {p[:-1] + "ns"}
  if p.endswith("il"):
    return {p[:-2] + "is"}
  if p.endswith("l"):
    return {p[:-1] + "is"}
  return set()


def flexionar_nome(nome: str) -> set[str]:
  """Singular e plural. Em "saco de lixo" muda só o núcleo; em "roupa suja", todas as palavras."""
  ps = nome.split()
  formas = {nome}
  for pl in plural(ps[0]):
    formas.add(" ".join([pl] + ps[1:]))
  if len(ps) > 1 and not set(ps) & {"de", "do", "da", "dos", "das", "no", "na", "para", "pra", "com"}:
    combos = [sorted(plural(p) or {p}) for p in ps]
    formas.add(" ".join(c[0] for c in combos))
  return formas


def flexionar_adjetivo(palavra: str) -> set[str]:
  """Gênero e número da última palavra: "muito sujo" -> suja, sujos, sujas."""
  ps = palavra.split()
  u = ps[-1]
  if u.endswith("o"):
    var = {u[:-1] + "a", u + "s", u[:-1] + "as"}
  elif u.endswith("a"):
    var = {u[:-1] + "o", u + "s", u[:-1] + "os"}
  else:
    var = plural(u)
  return {palavra} | {" ".join(ps[:-1] + [v]) for v in var}


# ---------- Banco ----------

class Banco:
  def __init__(self, dados: dict):
    self.dados = dados
    self.objetos = {o["lema"]: o for o in dados["objetos"]}
    self.verbos = {v["lema"]: v for v in dados["verbos"]}
    self.mods = {m["id"]: m for m in dados["modificadores"]}
    self.graus = dados["graus"]
    self.negacao = set(dados["negacao"])
    self.formas = gerar_formas(dados)
    self.vocab = {w for f in self.formas for w in f.split()}

  def tipos_de(self, forma: str) -> set[str]:
    r = set()
    for papel, lema in self.formas.get(forma, []):
      if papel == "o":
        r.add(self.objetos[lema]["tipo"])
      elif papel == "v":
        r |= set(self.verbos[lema]["tipos"])
    return r


def gerar_formas(d: dict) -> dict:
  """forma -> lista de [papel, lema]. papel: v verbo, o objeto, m modificador."""
  lex = defaultdict(set)
  for v in d["verbos"]:
    for f in conjugar(v["lema"]):
      lex[f].add(("v", v["lema"]))
  for o in d["objetos"]:
    for f in flexionar_nome(o["lema"]):
      lex[f].add(("o", o["lema"]))
  for m in d["modificadores"]:
    for p in m["palavras"]:
      for f in flexionar_adjetivo(p):
        lex[f].add(("m", m["id"]))
  return {k: sorted(map(list, v)) for k, v in sorted(lex.items())}


def damerau(a: str, b: str, limite: int) -> int:
  if abs(len(a) - len(b)) > limite:
    return limite + 1
  d = [[0] * (len(b) + 1) for _ in range(len(a) + 1)]
  for i in range(len(a) + 1):
    d[i][0] = i
  for j in range(len(b) + 1):
    d[0][j] = j
  for i in range(1, len(a) + 1):
    for j in range(1, len(b) + 1):
      c = 0 if a[i - 1] == b[j - 1] else 1
      d[i][j] = min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + c)
      if i > 1 and j > 1 and a[i - 1] == b[j - 2] and a[i - 2] == b[j - 1]:
        d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1)
  return d[-1][-1]


def corrigir(toks: list[str], b: Banco) -> list[str]:
  """Troca palavras fora do vocabulário (4+ letras) pela mais próxima: distância 1 até 7 letras, 2 a partir de 8,
  mesma inicial. Desempata pela vizinha que forma expressão, pelo único objeto, pela categoria das outras palavras
  da frase e por formas do mesmo lema. Devolve a lista de correções; toks muda no lugar."""
  correcoes = []
  for k, tk in enumerate(toks):
    if len(tk) < 4 or tk in b.vocab or tk in VAZIAS or tk in b.graus or tk in b.negacao:
      continue
    lim = 1 if len(tk) < 8 else 2
    cands = sorted({f for f in b.vocab if f[0] == tk[0] and damerau(tk, f, lim) <= lim})
    antes, depois = toks[k - 1] if k else "", toks[k + 1] if k + 1 < len(toks) else ""
    vizinhas = [c for c in cands if f"{antes} {c}" in b.formas or f"{c} {depois}" in b.formas]
    objetos = [c for c in cands if any(e[0] == "o" for e in b.formas.get(c, []))]
    for filtro in (vizinhas, objetos):
      if len(cands) > 1 and len(filtro) == 1:
        cands = filtro
    if len(cands) > 1 and any(c in b.formas for c in cands):  # palavra solta vence pedaço de expressão
      cands = [c for c in cands if c in b.formas]
    if len(cands) > 1:  # "lavr a louca": lavar (cozinha e limpeza), não lavrar (finanças)
      contexto = set().union(*[b.tipos_de(w) for j, w in enumerate(toks) if j != k])
      no_contexto = [c for c in cands if b.tipos_de(c) & contexto]
      if no_contexto and len({tuple(map(tuple, b.formas[c])) for c in no_contexto}) == 1:
        cands = no_contexto
    if len(cands) > 1:
      comuns = set.intersection(*[{tuple(e) for e in b.formas[c]} for c in cands])
      if comuns:  # "lavr": lava, lavar, lave e lavo são todos o verbo lavar
        cands = [next((c for c in cands if any(c == e[1] for e in comuns)), cands[0])]
    if len(cands) == 1:
      toks[k] = cands[0]
      correcoes.append(f"{tk} -> {cands[0]}")
    elif cands:
      correcoes.append(f"{tk}: {', '.join(cands[:4])}?")
  return correcoes


def detectar(frase: str, b: Banco, tipo_escolhido: str = "outros") -> dict:
  """Lê a frase e devolve a receita (o que o app manda ao servidor) e a faixa de pontos."""
  toks = normalizar(frase).split()
  correcoes = corrigir(toks, b)

  # Maior trecho primeiro, em duas camadas independentes: tarefa (verbos e objetos) e modificadores.
  achados = []
  for camada in ({"v", "o"}, {"m"}):
    i = 0
    while i < len(toks):
      for n in range(min(5, len(toks) - i), 0, -1):
        trecho = " ".join(toks[i:i + n])
        entradas = [e for e in b.formas.get(trecho, []) if e[0] in camada]
        if entradas:
          achados.append((i, n, trecho, entradas))
          i += n
          break
      else:
        i += 1
  achados.sort(key=lambda a: a[0])

  # Palavra que é verbo e objeto ("compra", "lixo" de lixar): no começo e seguida de artigo é verbo ("lava a louça");
  # depois de artigo, preposição ou de outro verbo, é objeto. Cada palavra conta uma vez, mesmo repetida.
  objetos, verbos, mods = [], [], []
  viu_verbo = False
  for pos, n, trecho, entradas in achados:
    papeis = {e[0] for e in entradas}
    if {"v", "o"} <= papeis:
      seguinte = toks[pos + n] if pos + n < len(toks) else ""
      if any(e[0] == "o" and e[1] in [o[1] for o in objetos] for e in entradas):
        papeis = {"o"}  # repetida: já foi lida como objeto
      elif pos == 0:
        papeis = {"v"} if seguinte in ARTIGOS else {"o"}
      else:
        papeis = {"o"} if viu_verbo or toks[pos - 1] in VAZIAS else {"v", "o"}
    for papel, lema in entradas:
      if papel not in papeis:
        continue
      if papel == "o" and lema not in [o[1] for o in objetos]:
        objetos.append((pos, lema))
      elif papel == "v" and lema not in verbos:
        verbos.append(lema)
      elif papel == "m":
        mods.append((pos, n, trecho, lema))
    viu_verbo |= "v" in papeis

  # Núcleo: o objeto de expressão mais longa; empate fica com o primeiro da frase.
  nucleo = max(objetos, key=lambda o: (len(o[1].split()), -o[0]))[1] if objetos else None
  if nucleo:
    tipo = b.objetos[nucleo]["tipo"]
  elif verbos:
    tipo = b.verbos[verbos[0]]["tipo"]
  else:
    tipo = tipo_escolhido
  # Verbo: o que tem valor próprio e combina com a categoria; senão o primeiro com valor; senão um genérico.
  fortes = [v for v in verbos if not b.verbos[v]["neutro"]]
  verbo = next((v for v in fortes if tipo in b.verbos[v]["tipos"]), fortes[0] if fortes else verbos[0] if verbos else None)
  if nucleo and verbo in fortes and tipo not in b.verbos[verbo]["tipos"]:
    tipo = b.verbos[verbo]["tipo"]  # "comprar pão" é compras, mesmo que pão seja da cozinha
  extras = [o[1] for o in objetos if o[1] != nucleo][:MAX_EXTRAS]

  aplicados, ignorados = [], []
  for pos, n, trecho, ident in mods:
    m = b.mods[ident]
    antes = toks[max(0, pos - 3):pos]
    if set(antes) & b.negacao:
      ignorados.append(f"{trecho} (negado)")
      continue
    if "*" not in m["categorias"] and tipo not in m["categorias"]:
      ignorados.append(f"{trecho} (não vale para {tipo})")
      continue
    grau = next((b.graus[w] for w in reversed(antes[-2:]) if w in b.graus), 1.0)
    depois = toks[pos + n:pos + n + 1]
    if depois and depois[0] in b.graus and b.graus[depois[0]] > 1:  # "sujo demais"
      grau = max(grau, b.graus[depois[0]])
    ja = next((a for a in aplicados if a["id"] == ident), None)
    if ja:  # repetido não soma de novo; fica o grau mais forte
      ja["grau"] = max(ja["grau"], grau)
    else:
      aplicados.append({"id": ident, "grau": grau})

  receita = {"objetos": ([nucleo] if nucleo else []) + extras, "verbo": verbo, "mods": aplicados}
  lo, hi, motor = faixa(b, receita)
  return {"frase": frase, "tipo": tipo, "receita": receita, "faixa": [lo, hi], "motor": motor,
          "ignorados": ignorados, "correcoes": correcoes,
          "chips": [m["id"] for m in b.dados["modificadores"] if "*" in m["categorias"] or tipo in m["categorias"]]}


def faixa(b: Banco, receita: dict):
  """A mesma conta do servidor. Devolve (mínimo, máximo, motor)."""
  objs, verbo, mods = receita["objetos"], receita["verbo"], receita["mods"]
  if objs:
    o = b.objetos[objs[0]]
    lo, hi = o["min"], o["max"]
    if verbo and not b.verbos[verbo]["neutro"]:  # verbo e objeto: a média das duas faixas
      lo, hi = (lo + b.verbos[verbo]["min"]) / 2, (hi + b.verbos[verbo]["max"]) / 2
  elif verbo:
    lo, hi = b.verbos[verbo]["min"], b.verbos[verbo]["max"]
  elif mods:
    lo, hi = SO_MODS
  else:
    return SORTE[0], SORTE[1], "sorte"
  for e in objs[1:1 + MAX_EXTRAS]:
    lo += EXTRA * b.objetos[e]["min"]
    hi += EXTRA * b.objetos[e]["max"]
  soma, fator = 0.0, 1.0
  for a in mods:
    e = b.mods[a["id"]]["efeito"]
    soma += e.get("soma", 0) * a["grau"]
    fator *= 1 + (e.get("fator", 1) - 1) * a["grau"]
  fator = min(max(fator, FATOR[0]), FATOR[1])
  ajustar = lambda v: max(5, min(100, arredondar((v + soma) * fator)))
  return ajustar(lo), ajustar(hi), "palavras"


def escrever_fonte(d: dict):
  linhas = lambda xs: ",\n".join("  " + json.dumps(x, ensure_ascii=False) for x in xs)
  FONTE.write_text('{\n "versao": %d,\n "graus": %s,\n "negacao": %s,\n "modificadores": [\n%s\n ],\n'
                   ' "verbos": [\n%s\n ],\n "objetos": [\n%s\n ]\n}\n' % (
                     d["versao"], json.dumps(d["graus"]), json.dumps(d["negacao"]), linhas(d["modificadores"]),
                     linhas(d["verbos"]), linhas(d["objetos"])), encoding="utf-8")


# ---------- Saídas geradas ----------

def sql(d: dict) -> str:
  q = lambda s: "'" + s.replace("'", "''") + "'"
  num = lambda v: "null" if v is None else repr(float(v)) if isinstance(v, float) else str(v)
  arr = lambda xs: "array[" + ",".join(q(x) for x in xs) + "]::text[]"
  linhas = []
  for o in d["objetos"]:
    linhas.append(f"({q(o['lema'])},'objeto',{q(o['tipo'])},{o['min']},{o['max']},null,null,null,false)")
  for v in d["verbos"]:
    linhas.append(f"({q(v['lema'])},'verbo',{q(v['tipo'])},{v['min']},{v['max']},null,null,{arr(v['tipos'])},{str(v['neutro']).lower()})")
  for m in d["modificadores"]:
    e = m["efeito"]
    linhas.append(f"({q(m['id'])},'mod',null,null,null,{num(e.get('fator'))},{num(e.get('soma'))},{arr(m['categorias'])},false)")
  for g, f in d["graus"].items():
    linhas.append(f"({q(g)},'grau',null,null,null,{num(f)},null,null,false)")
  return ("-- Gerado por docs/catalogo/lexico.py a partir de docs/catalogo/palavras.json. Não edite à mão:\n"
          "-- mude o JSON, rode `python docs/catalogo/lexico.py gerar` e publique como migração nova.\n\n"
          "create table if not exists private.words (\n"
          "  lemma text not null,\n"
          "  role text not null check (role in ('objeto','verbo','mod','grau')),\n"
          "  type public.task_type,\n"
          "  vmin int check (vmin between 1 and 100),\n"
          "  vmax int check (vmax between 1 and 100),\n"
          "  factor numeric,\n"
          "  plus numeric,\n"
          "  types text[],\n"
          "  neutral boolean not null default false,\n"
          "  primary key (role, lemma),\n"
          "  check (vmin <= vmax)\n"
          ");\n"
          "revoke all on private.words from public, anon, authenticated;\n"
          "delete from private.words;\n"
          "insert into private.words (lemma, role, type, vmin, vmax, factor, plus, types, neutral) values\n"
          + ",\n".join(linhas) + ";\n")


def tabela(d: dict) -> str:
  L = ["# Banco de palavras", "",
       "Gerado por `python docs/catalogo/lexico.py gerar` a partir de `palavras.json`. Não edite à mão.", "",
       "## Modificadores", "", "| Modificador | Efeito | Vale para | Palavras |", "|---|---|---|---|"]
  for m in d["modificadores"]:
    e = m["efeito"]
    ef = f"{e['soma']:+d}" if "soma" in e else f"x{e['fator']:g}"
    L.append(f"| {m['rotulo']} | {ef} | {', '.join(m['categorias']).replace('*', 'todas')} | {', '.join(m['palavras'][:6])} |")
  L += ["", "## Graus", "", ", ".join(f"{g} x{f:g}" for g, f in d["graus"].items()), "",
        "## Verbos", "", "Genéricos, que não mudam o valor: " + ", ".join(v["lema"] for v in d["verbos"] if v["neutro"]), "",
        ", ".join(f"{v['lema']} {v['min']}" + (f"–{v['max']}" if v["max"] != v["min"] else "")
                  for v in d["verbos"] if not v["neutro"])]
  porcat = defaultdict(list)
  for o in d["objetos"]:
    porcat[o["tipo"]].append(o)
  L += ["", "## Objetos", ""]
  for tipo, os_ in porcat.items():
    L += [f"### {tipo}", "", ", ".join(f"{o['lema']} {o['min']}" + (f"–{o['max']}" if o["max"] != o["min"] else "")
                                       for o in os_), ""]
  return "\n".join(L) + "\n"


EXEMPLOS = ["levar o lixo bem pesado pra fora", "tirar o lixo reciclável, não está pesado", "lixu do banheiro nojento",
            "passar pano na casa intera", "louça do churrasco", "guardar a louça", "lavr a louca",
            "trocar a lâmpada do quarto rapidinho", "algo bem pesado", "xyzzy qwerty", "faxina na casa toda com ajuda",
            "aspirar o tapete cheio de pelo de cachorro", "marcar consulta no dentista", "estudar"]


def main():
  sys.stdout.reconfigure(encoding="utf-8")
  cmd = sys.argv[1] if len(sys.argv) > 1 else "gerar"
  d = json.loads(FONTE.read_text(encoding="utf-8"))
  b = Banco(d)
  if cmd == "gerar":
    ASSET.parent.mkdir(parents=True, exist_ok=True)
    asset = {"versao": d["versao"], "formas": b.formas, "graus": d["graus"], "negacao": d["negacao"],
             "vazias": sorted(VAZIAS),
             "objetos": {o["lema"]: [o["tipo"], o["min"], o["max"]] for o in d["objetos"]},
             "verbos": {v["lema"]: [v["tipo"], v["min"], v["max"], v["neutro"], v["tipos"]] for v in d["verbos"]},
             "mods": [{"id": m["id"], "rotulo": m["rotulo"], "soma": m["efeito"].get("soma", 0),
                       "fator": m["efeito"].get("fator", 1), "tipos": m["categorias"]} for m in d["modificadores"]]}
    ASSET.write_text(json.dumps(asset, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    MIGRACAO.write_text(sql(d), encoding="utf-8")
    (AQUI / "PALAVRAS.md").write_text(tabela(d), encoding="utf-8")
    sys.path.insert(0, str(AQUI.parent / "ia"))
    from gold import G
    vetores = [detectar(f, b) for f in EXEMPLOS + [g[0] for g in G]]
    VETORES.write_text(json.dumps([{k: v[k] for k in ("frase", "tipo", "receita", "faixa", "motor")} for v in vetores],
                                  ensure_ascii=False, indent=0), encoding="utf-8")
    print(f"{len(b.formas)} formas, {len(d['objetos'])} objetos, {len(d['verbos'])} verbos, "
          f"{len(d['modificadores'])} modificadores, {len(vetores)} vetores de teste")
  elif cmd == "detectar":
    r = detectar(" ".join(sys.argv[2:]), b)
    r["sorteio"] = random.randint(*r["faixa"])
    print(json.dumps(r, ensure_ascii=False, indent=1))
  elif cmd == "medir":
    sys.path.insert(0, str(AQUI.parent / "ia"))
    from gold import G
    pontos = lambda e, d_, u: int(5 + 95 * ((2 * (e - 1) + 2 * (d_ - 1) + (u - 1)) / 20.0) ** 2 + 0.5)
    cat_ok = faixa_ok = 0
    for frase, tipo, e, d_, u in G:
      r = detectar(frase, b)
      p = pontos(e, d_, u)
      c, f = r["tipo"] == tipo, r["faixa"][0] <= p <= r["faixa"][1]
      cat_ok += c
      faixa_ok += f
      if not (c and f):
        print(f"{'ok' if c else 'XX'}  {frase}: {r['tipo']} (esperado {tipo}) {r['receita']['objetos']} "
              f"{r['receita']['verbo']} faixa {r['faixa']} {'contém' if f else 'NÃO contém'} {p}")
    print(f"\n{len(G)} frases: categoria certa {cat_ok}, pontos antigos dentro da faixa {faixa_ok}")
  else:
    print(__doc__)


if __name__ == "__main__":
  main()
