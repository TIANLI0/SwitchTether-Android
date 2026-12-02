package io.github.tianli0.switchtether.ui.markdown

/**
 * Lightweight, zero-dependency LaTeX → Unicode typographic formatter for native Compose rendering
 * of display (`$$...$$`) and inline (`$...$`) mathematical expressions (no WebView).
 */
object MathFormatter {
    private val SYMBOLS: Map<String, String> = mapOf(
        // Greek lowercase
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ε", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
        "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ",
        "upsilon" to "υ", "phi" to "φ", "varphi" to "φ", "chi" to "χ",
        "psi" to "ψ", "omega" to "ω",
        // Greek uppercase
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Upsilon" to "Υ",
        "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
        // Operators & relations
        "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓",
        "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "ne" to "≠", "neq" to "≠",
        "approx" to "≈", "equiv" to "≡", "sim" to "∼", "simeq" to "≃", "cong" to "≅",
        "propto" to "∝", "infty" to "∞", "partial" to "∂", "nabla" to "∇",
        "forall" to "∀", "exists" to "∃", "nexists" to "∄", "emptyset" to "∅", "varnothing" to "∅",
        "in" to "∈", "notin" to "∉", "ni" to "∋",
        "subset" to "⊂", "supset" to "⊃", "subseteq" to "⊆", "supseteq" to "⊇",
        "cup" to "∪", "cap" to "∩", "setminus" to "∖",
        "land" to "∧", "lor" to "∨", "lnot" to "¬", "neg" to "¬",
        "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "leftrightarrow" to "↔",
        "Rightarrow" to "⇒", "Leftarrow" to "⇐", "Leftrightarrow" to "⇔", "implies" to "⇒", "iff" to "⇔",
        "mapsto" to "↦",
        "sum" to "∑", "prod" to "∏", "int" to "∫", "iint" to "∬", "oint" to "∮",
        "dots" to "…", "ldots" to "…", "cdots" to "⋯", "vdots" to "⋮",
        "therefore" to "∴", "because" to "∵", "angle" to "∠", "degree" to "°",
        "circ" to "∘", "oplus" to "⊕", "otimes" to "⊗", "perp" to "⊥", "parallel" to "∥",
        "ell" to "ℓ", "hbar" to "ℏ", "Re" to "ℜ", "Im" to "ℑ", "aleph" to "ℵ",
        "quad" to "  ", "qquad" to "    ", "," to " ", ";" to " ", ":" to " ", "!" to "",
    )

    private val SUPERSCRIPTS: Map<Char, Char> = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ',
    )

    private val SUBSCRIPTS: Map<Char, Char> = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
        'a' to 'ₐ', 'e' to 'ₑ', 'o' to 'ₒ', 'x' to 'ₓ', 'i' to 'ᵢ',
        'j' to 'ⱼ', 'k' to 'ₖ', 'n' to 'ₙ', 'm' to 'ₘ', 'p' to 'ₚ', 'r' to 'ᵣ', 't' to 'ₜ',
    )

    private val TEXT_WRAPPERS = setOf("text", "textrm", "mathrm", "mathbf", "mathit", "mathsf", "mathtt", "mathbb", "mathcal", "operatorname", "boldsymbol")

    fun formatLatex(raw: String): String {
        val s = raw.trim()
            .replace("\\left", "")
            .replace("\\right", "")
            .replace("\\bigl", "")
            .replace("\\bigr", "")
            .replace("\\Bigl", "")
            .replace("\\Bigr", "")
        return renderSegment(s).replace(Regex(" {2,}"), " ").trim()
    }

    private fun renderSegment(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val next = s[i + 1]
                if (next == '\\') {
                    out.append('\n')
                    i += 2
                    continue
                }
                if (!next.isLetter()) {
                    val sym = SYMBOLS[next.toString()]
                    if (sym != null) out.append(sym) else out.append(next)
                    i += 2
                    continue
                }
                var j = i + 1
                while (j < s.length && s[j].isLetter()) j++
                val cmd = s.substring(i + 1, j)
                when {
                    cmd == "frac" || cmd == "dfrac" || cmd == "tfrac" -> {
                        val (num, afterNum) = readGroup(s, j)
                        val (den, afterDen) = readGroup(s, afterNum)
                        if (num != null && den != null) {
                            val n = renderSegment(num).trim()
                            val d = renderSegment(den).trim()
                            val nFmt = if (n.length > 2 && n.any { it in "+- " }) "($n)" else n
                            val dFmt = if (d.length > 2 && d.any { it in "+- " }) "($d)" else d
                            out.append("$nFmt/$dFmt")
                            i = afterDen
                            continue
                        }
                    }
                    cmd == "sqrt" -> {
                        var k = j
                        while (k < s.length && s[k] == ' ') k++
                        // Optional nth root [n]
                        var rootIdx: String? = null
                        if (k < s.length && s[k] == '[') {
                            val close = s.indexOf(']', k + 1)
                            if (close > k) {
                                rootIdx = renderSegment(s.substring(k + 1, close)).trim()
                                k = close + 1
                            }
                        }
                        val (body, after) = readGroup(s, k)
                        if (body != null) {
                            val b = renderSegment(body).trim()
                            rootIdx?.let { out.append(toScript(it, SUPERSCRIPTS) ?: it) }
                            out.append(if (b.length == 1) "√$b" else "√($b)")
                            i = after
                            continue
                        }
                    }
                    cmd in TEXT_WRAPPERS -> {
                        val (body, after) = readGroup(s, j)
                        if (body != null) {
                            out.append(if (cmd == "text" || cmd == "textrm") body else renderSegment(body))
                            i = after
                            continue
                        }
                    }
                    cmd in SYMBOLS -> {
                        out.append(SYMBOLS[cmd])
                        i = j
                        continue
                    }
                }
                // Unknown LaTeX command (e.g. \sin, \log, \max): emit its readable name.
                out.append(cmd)
                i = j
                continue
            }
            if ((c == '^' || c == '_') && i + 1 < s.length) {
                val map = if (c == '^') SUPERSCRIPTS else SUBSCRIPTS
                val (group, after) = readGroupOrSingle(s, i + 1)
                if (group != null) {
                    val rendered = renderSegment(group)
                    val scripted = toScript(rendered, map)
                    if (scripted != null) {
                        out.append(scripted)
                    } else {
                        out.append(c)
                        if (rendered.length > 1) out.append('(').append(rendered).append(')') else out.append(rendered)
                    }
                    i = after
                    continue
                }
            }
            if (c == '{' || c == '}') {
                i++
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun toScript(text: String, map: Map<Char, Char>): String? {
        if (text.isEmpty()) return null
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val mapped = map[ch] ?: return null
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun readGroup(s: String, from: Int): Pair<String?, Int> {
        var k = from
        while (k < s.length && s[k] == ' ') k++
        if (k >= s.length || s[k] != '{') return null to from
        var depth = 0
        var i = k
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i++
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return s.substring(k + 1, i) to (i + 1)
                }
            }
            i++
        }
        return null to from
    }

    private fun readGroupOrSingle(s: String, from: Int): Pair<String?, Int> {
        if (from >= s.length) return null to from
        if (s[from] == '{') return readGroup(s, from)
        if (s[from] == '\\') {
            var j = from + 1
            while (j < s.length && s[j].isLetter()) j++
            return s.substring(from, j) to j
        }
        return s.substring(from, from + 1) to (from + 1)
    }
}
