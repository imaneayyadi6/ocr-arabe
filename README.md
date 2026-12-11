# ocr-service

Service autonome qui lit une CIN marocaine à partir d'une photo ou d'un scan :

- **recto** : numéro de CIN, nom et prénom en français, et nom et prénom en arabe (avec PaddleOCR-VL, voir plus bas) ;
- **verso** : zone MRZ (numéro de CIN, nom, prénom, avec contrôle des chiffres de vérification).

Aucune image n'est conservée, et ni CIN ni nom n'apparaissent dans les logs. Le résultat est toujours à relire par une personne.

## Prérequis

- **JDK 25** et **Maven 3.9.x**
- **Tesseract 5** avec le fichier `eng.traineddata` :
  - Windows : installeur UB Mannheim (5.4.0), dossier par défaut `C:\Program Files\Tesseract-OCR` ;
  - Linux : `sudo apt install tesseract-ocr` (`eng.traineddata` est inclus), puis indiquer son dossier
    dans `OCR_TESSDATA` (par exemple `/usr/share/tesseract-ocr/5/tessdata`) : le défaut est le chemin Windows.
- Les **modèles PaddleOCR** (format ONNX), fournis dans le dossier `models/` :

  | Fichier | Rôle | SHA-256 |
  |---|---|---|
  | `det.onnx` | Détection des zones de texte | `4D97C44A20D30A81AAD087D6A396B08F786C4635742AFC391F6621F5C6AE78AE` |
  | `rec_latin.onnx` | Reconnaissance du texte latin | `B20BD37C168A570F583AFBC8CD7925603890EFBCDC000A59E22C269D160B5F5A` |

  Vérification sous Windows : `Get-FileHash models\*.onnx`

## PaddleOCR-VL (recto, latin et arabe)

Le recto est lu en priorite par **PaddleOCR-VL 1.6** (Baidu, licence Apache 2.0), un modele vision-langage
qui lit aussi l'**arabe** (champs `nomArabe` et `prenomArabe`). Le backend reste 100 % Java :

1. le detecteur PaddleOCR (`det.onnx`, en Java via ONNX Runtime) trouve chaque ligne de texte ;
2. chaque ligne est envoyee a PaddleOCR-VL, servi en local par **llama-server** (llama.cpp, programme
   C++ comme Tesseract), via HTTP sur `127.0.0.1` ;
3. les regles de mise en page Java retrouvent CIN, nom, prenom (et l'ordre nom/prenom du modele de carte).

Si le serveur ne repond pas, le recto est lu comme avant (PaddleOCR classique, puis Tesseract), sans erreur.

**Installation (Windows, GPU NVIDIA conseille) :**

- llama.cpp, **version b13083** (celle avec laquelle tout a ete teste ; une autre version peut se comporter
  differemment avec ce modele) : page https://github.com/ggml-org/llama.cpp/releases/tag/b13083, archives
  `llama-b13083-bin-win-cuda-12.4-x64.zip` **et** `cudart-llama-bin-win-cuda-12.4-x64.zip`, dezippees toutes
  les deux dans `%USERPROFILE%\tools\llama.cpp` (il faut un GPU NVIDIA avec un pilote recent) ;
  sans GPU NVIDIA : `llama-b13083-bin-win-cpu-x64.zip` seule.
  Verification : `& "$env:USERPROFILE\tools\llama.cpp\llama-server.exe" --version` affiche `build 13083`.
- modele officiel : `PaddleOCR-VL-1.6-GGUF.gguf` et `PaddleOCR-VL-1.6-GGUF-mmproj.gguf` depuis
  https://huggingface.co/PaddlePaddle/PaddleOCR-VL-1.6-GGUF, dans `models/paddleocr-vl/` (1,7 Go, non commite).

  | Fichier | SHA-256 |
  |---|---|
  | `PaddleOCR-VL-1.6-GGUF.gguf` | `F3AE46EC885050ACF4B3D31944431E1FD90D50664FB09126AF4A3C050BA14EE8` |
  | `PaddleOCR-VL-1.6-GGUF-mmproj.gguf` | `204D757D7610D9B3FAAB10D506D69E5B244E32BF765E2BAB2D0167E65E0A058A` |

**Lancement**, depuis la racine du projet, dans un terminal a part, **avant** le service :

```
powershell -ExecutionPolicy Bypass -File .\scripts\start-paddleocr-vl.ps1
```

(`-ExecutionPolicy Bypass` evite l'erreur « l'execution de scripts est desactivee sur ce systeme », frequente
sous Windows ; elle ne vaut que pour cette commande.) Le serveur est pret quand
http://127.0.0.1:8090/health repond `{"status":"ok"}` (le chargement du modele prend quelques secondes).

**Linux / macOS (non teste)** : sur la meme page b13083, prendre `llama-b13083-bin-ubuntu-x64.tar.gz` (Linux,
processeur), ou `llama-b13083-bin-ubuntu-cuda-12.8-x64.tar.gz` **et** `cudart-llama-b13083-bin-ubuntu-cuda-12.8-x64.tar.gz`
(Linux, GPU NVIDIA), ou `llama-b13083-bin-macos-arm64.tar.gz` (Mac Apple Silicon). Puis, depuis la racine du
projet, lancer avec le `llama-server` de l'archive la meme commande que le script :

```
llama-server -m models/paddleocr-vl/PaddleOCR-VL-1.6-GGUF.gguf \
  --mmproj models/paddleocr-vl/PaddleOCR-VL-1.6-GGUF-mmproj.gguf \
  --host 127.0.0.1 --port 8090 --temp 0 -ngl 99 -np 4 -c 8192
```

**Vitesse :** mesuree sur un portable avec GPU NVIDIA RTX 4060 (8 Go) : 1,5 a 4 secondes par carte. Sans GPU
NVIDIA, ca marche aussi mais plus lentement ; la duree sur processeur seul n'a pas ete mesuree. Au-dela de
`OCR_VL_TIMEOUT_MS` (30 s par ligne par defaut), le recto est lu par PaddleOCR classique, sans les noms arabes.

Au demarrage du service, la ligne `PaddleOCR-VL configure : http://127.0.0.1:8090` doit apparaitre, et chaque
lecture du recto journalise `Lecture recto (paddleocr-vl)`.

**Controle des noms en arabe :** chaque ligne arabe lue par PaddleOCR-VL est relue par le modele arabe officiel
de PaddleOCR (`models/rec_arabic.onnx` + `models/rec_arabic.yml`, en Java via ONNX Runtime), et un nom arabe
n'est renvoye **que s'il s'ecrit comme le nom en francais de la carte, lettre par lettre** : خ = KH, ش = CH,
ك = K, C ou G, ي = I, Y ou E, و = OU, O ou U, l'article ال = EL, E ou rien (`الوزاني` = `OUAZZANI`) ; les
voyelles courtes francaises peuvent etre sautees. `كديجة` est refuse pour `KHADIJA`, `ابوب` pour `AYOUB`, `يلي` pour
`LAILA`. Les deux lectures d'accord donnent `CONFIRME` ; une
seule qui correspond suffit. Chaque nom arabe va dans le champ du nom francais auquel il correspond (jamais
selon l'ordre des lignes). Si le detecteur n'a pas trouve la ligne arabe (photo floue, penchee) ou l'a coupee,
la bande ou elle est imprimee, a cote du nom francais, est relue. Si rien ne correspond, le champ est **vide**
et l'alerte « Nom ou prenom en arabe non confirme : saisissez-le manuellement » est renvoyee.

Test sur une vraie carte degradee (12 versions : gris, noir et blanc, flou leger/moyen/fort, penchee de -10 a
20 degres, combinaisons) : CIN, nom et prenom en francais 12/12, prenom arabe 12/12, nom arabe 8/12 et vide
avec alerte sur les 4 autres (flou moyen ou fort, penchee 5 degres, gris + flou + penchee). **Aucune valeur fausse.**

Test sur 60 cartes fictives (20 noms marocains x 3 versions : nette, gris + flou + JPEG, photo penchee sur une
table) : CIN, nom et prenom en francais 60/60 ; prenom arabe 50/60, nom arabe 57/60. Les 13 autres sont le bon nom
avec une difference d'orthographe que les deux modeles font : hamza absente (`انس` pour `أنس`, `الياس` pour `إلياس`),
`ي` pour `ى` en fin de mot (`سلمي` pour `سلمى`), ou un `ي` manquant (`الشرابي` pour `الشرايبي`). **Limite :**
l'orthographe exacte (hamza, ى) est a verifier par l'agent.

**Correction avec la liste des noms connus** (`src/main/resources/noms-connus/prenoms.txt` et `noms.txt`, environ
600 prenoms et noms marocains courants, un par ligne). Une lecture arabe qui differe d'**une lettre** (point,
hamza, ى, lettre sautee) d'un nom de la liste qui se prononce comme le nom francais est remplacee par ce nom
(`سناع` -> `سناء`, `هذي` -> `هدى`, `يمان` -> `إيمان`, `انس` -> `أنس`) ; statut `CORRIGE_PAR_LISTE`. On part toujours
de ce qui est lu sur l'image : sans lecture, rien n'est invente ; un nom de la liste n'est pas touche ; un nom
rare absent de la liste reste tel que lu ; une lettre lue n'est jamais effacee (sinon `أمنية` deviendrait `منية`) ;
deux noms aussi proches : pas de correction. Pour couvrir plus de
noms, ajoutez-les aux fichiers (une ligne chacun, ecrits comme sur la CIN).

Test a l'aveugle (30 noms jamais utilises, 90 cartes, liste ecrite avant le choix des noms), sans puis avec la
liste : prenom arabe exact 65 -> 83/90, faux 6 -> 1 ; nom arabe exact 75 -> 80/90, faux 0 -> 0. Les noms absents
de la liste ne changent pas (aucun abime).

Ensuite, l'alif peut s'ecrire OU (`أسامة` = OUSSAMA) et l'article ال peut s'ecrire L seul (`العمراني` = LAMRANI,
`العروسي` = LAAROUSSI). Nouveau test a l'aveugle (25 autres noms, 75 cartes, dont 11 noms de famille en L) :
CIN et prenom en francais 75/75, nom en francais 72/75 ; prenom arabe exact 71/75, vide 4, faux 0 ; nom arabe
exact 69/75, orthographe 2, vide 3, faux 1 (`فكر` lu pour `فاكر` sur une photo penchee).

Puis : la voyelle du debut peut ne pas s'ecrire en francais (`إدريس` = DRISS, `إبراهيم` = BRAHIM) ; une CIN dont
la lettre `I` est lue comme le chiffre `1` (`1975411`) est reconnue (`I975411`, seulement 7 ou 8 chiffres seuls,
jamais le CAN de 6 chiffres) ; et le **nom et le prenom en francais sont relus par le modele latin** de
PaddleOCR (`rec_latin.onnx`). PaddleOCR-VL change parfois une lettre (`OUDGHIRE` pour `OUDGHIRI`, `EL OUAF` pour
`EL OUAFI`) : si les deux lectures different, la valeur de PaddleOCR-VL est gardee et l'alerte « Nom en francais a
verifier : lu "OUDGHIRE", seconde lecture "OUDGHIRI" » est renvoyee. Test a l'aveugle (20 autres noms, 60 cartes) :
CIN 57/60 (les 3 autres : `I` lu `1`, d'ou la regle ci-dessus, ajoutee apres ce test), prenom et nom en
francais 60/60 sans fausse alerte ; prenom arabe 59/60 (1 vide), nom arabe 56/60
(3 vides, 1 faux : `لهلالي` pour `الهلالي`). Les deux noms francais mal lus avant (`OUDGHIRI`, `EL OUAFI`) donnent
l'alerte sur leurs 6 cartes.

| Fichier | Source | SHA-256 |
|---|---|---|
| `rec_arabic.onnx` | `inference.onnx` de https://huggingface.co/PaddlePaddle/arabic_PP-OCRv5_mobile_rec_onnx | `799113EBF267FBE742DEB99EB36E8D42C9DDC5291CEACF92ADD41B4D52A59110` |
| `rec_arabic.yml` | `inference.yml` du meme depot (liste des caracteres) | |

**Limites connues :** un modele VL peut inventer du texte sur une zone sans texte (photo, embleme) : ces zones
sont ecartees et une reponse de plusieurs lignes pour une seule ligne est ignoree. PaddleOCR-VL lit parfois mal
les prenoms arabes tres courts (une lettre confondue) : le controle croise vide alors le champ.

## Lancer en local

Depuis la racine du projet (le dossier qui contient `pom.xml` et `models/`) :

```
mvn spring-boot:run
```

Dans un IDE, lancer `OcrServiceApplication` avec la racine du projet comme dossier de travail, sinon `./models` ne sera pas trouvé.

Le service écoute sur le port **8087**. Au démarrage, ces quatre lignes doivent apparaître :

```
Moteur OCR pret : tessdata=..., langue=eng
Moteur PaddleOCR pret : ...
Modele arabe PaddleOCR pret : controle croise des noms en arabe actif
PaddleOCR-VL configure : http://127.0.0.1:8090
```

> **Attention :** si les modèles PaddleOCR ne sont pas trouvés, le service démarre quand même et lit le recto avec Tesseract, **sans erreur**, et beaucoup moins bien. Avant toute mesure, vérifiez que la ligne `Moteur PaddleOCR pret` est bien présente.
>
> De même, `PaddleOCR-VL configure` dit seulement que l'adresse est réglée, pas que le serveur tourne : s'il est arrêté, le recto est lu par PaddleOCR classique, **sans noms arabes et sans erreur**. Lancez donc `start-paddleocr-vl.ps1` avant le service, et vérifiez que chaque lecture journalise `Lecture recto (paddleocr-vl)`.

## Endpoints

Tous les endpoints reçoivent un fichier en `multipart/form-data`, dans le champ **`fichier`**. Formats acceptés : JPEG, PNG, BMP, TIFF, WEBP ou PDF (1re page), 10 Mo maximum.

| Méthode | Chemin | Rôle |
|---|---|---|
| POST | `/cin/recto` | Lit le recto : CIN, nom et prénom en français, nom et prénom en arabe |
| POST | `/cin` | Lit la MRZ du verso (pas d'arabe : la MRZ n'en contient pas) |
| POST | `/cin/auto` | Reconnaît la face envoyée puis la lit comme `/cin/recto` ou `/cin` |

Documentation interactive : http://localhost:8087/swagger-ui.html

Exemple :

```
curl -F "fichier=@carte-fictive.png" http://localhost:8087/cin/auto
```

Réponse (données fictives) :

```json
{
  "face": "recto",
  "cin": "AB123456",
  "nom": "EL IDRISSI",
  "prenom": "MOHAMED",
  "nomArabe": "الإدريسي",
  "prenomArabe": "محمد",
  "statut": "A_VERIFIER",
  "alertes": ["Lecture du recto : relisez tous les champs (aucun chiffre de controle au recto)"],
  "dureeMs": 1200
}
```

`statut` vaut `CIN_CONFIRMEE` (verso, MRZ contrôlée), `A_VERIFIER` (au moins un champ lu) ou `ILLISIBLE`.

Les erreurs sont renvoyées au format ProblemDetail (RFC 9457) : 400 (requête invalide), 413 (fichier trop lourd), 422 (fichier non lisible), 503 (moteur indisponible ou service occupé).

## Configuration

| Variable | Défaut | Rôle |
|---|---|---|
| `OCR_TESSDATA` | `C:/Program Files/Tesseract-OCR/tessdata` | Dossier de `eng.traineddata` |
| `OCR_PADDLE_DOSSIER` | `./models` | Dossier des modèles ONNX |
| `OCR_PADDLE_COTEMAX` | `960` | Plus grand côté de l'image donnée à la détection |
| `OCR_VL_URL` | `http://127.0.0.1:8090` | Serveur PaddleOCR-VL (llama-server), local uniquement ; vide = désactivé |
| `OCR_VL_TIMEOUT_MS` | `30000` | Temps maximum d'une lecture par PaddleOCR-VL |
| `OCR_LANGUE` | `eng` | Langue Tesseract |
| `OCR_BUDGET_MS` | `6000` | Temps maximum de lecture d'une carte |
| `OCR_LECTURES_SIMULTANEES` | `4` | Lectures en parallèle avant de répondre 503 |
| `OCR_MAX_FILE_SIZE` | `10MB` | Taille maximum du fichier |
| `SERVER_PORT` | `8087` | Port HTTP |

## Tests

```
mvn clean package
```

Les tests utilisent uniquement des images générées et des données fictives. Les tests qui ont besoin de Tesseract ou des modèles PaddleOCR sont ignorés si ceux-ci ne sont pas installés (`OCR_TESSDATA`, `OCR_PADDLE_DOSSIER`).

## Données

N'utilisez que des cartes fictives ou votre propre CIN. Aucune image de CIN ne doit être commitée ni envoyée à un service externe.
