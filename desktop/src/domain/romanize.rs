//! Lightweight zero-dependency offline romanization for Korean (Hangul -> Revised
//! Romanization) and Japanese (Hiragana / Katakana -> Hepburn Romaji).
//! Returns `None` when a line contains no Hangul or Kana so English/Indonesian lyrics
//! stay completely untouched with zero UI noise.

const HANGUL_INITIALS: [&str; 19] = [
    "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p",
    "h",
];

const HANGUL_MEDIALS: [&str; 21] = [
    "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we",
    "wi", "yu", "eu", "ui", "i",
];

const HANGUL_FINALS: [&str; 28] = [
    "", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "l", "l", "l", "p", "l", "m", "p", "p",
    "t", "t", "ng", "t", "t", "k", "t", "p", "t",
];

pub fn has_romanizable_script(text: &str) -> bool {
    text.chars().any(|c| {
        let cp = c as u32;
        (0xAC00..=0xD7A3).contains(&cp)
            || (0x3041..=0x3096).contains(&cp)
            || (0x30A1..=0x30F6).contains(&cp)
    })
}

/// Returns romanized text if the line contains Hangul or Kana, otherwise `None`.
pub fn romanize_line(text: &str) -> Option<String> {
    if !has_romanizable_script(text) {
        return None;
    }
    let chars: Vec<char> = text.chars().collect();
    let mut out = String::with_capacity(text.len() * 2);
    let mut i = 0usize;
    let mut last_vowel: Option<char> = None;
    let mut geminate = false;

    while i < chars.len() {
        let c = chars[i];
        let cp = c as u32;

        // Korean Hangul syllable decomposition
        if (0xAC00..=0xD7A3).contains(&cp) {
            let s_idx = (cp - 0xAC00) as usize;
            let init = s_idx / (21 * 28);
            let med = (s_idx % (21 * 28)) / 28;
            let fin = s_idx % 28;
            out.push_str(HANGUL_INITIALS[init]);
            out.push_str(HANGUL_MEDIALS[med]);
            out.push_str(HANGUL_FINALS[fin]);
            last_vowel = out.chars().last().filter(|ch| "aeiou".contains(*ch));
            geminate = false;
            i += 1;
            continue;
        }

        // Normalize Katakana to Hiragana for unified Hepburn mapping
        let hira = to_hiragana(c);

        // Sokuon (っ / ッ): doubles the leading consonant of the next kana
        if hira == 'っ' {
            geminate = true;
            i += 1;
            continue;
        }

        // Prolonged sound mark (ー): repeats the previous vowel
        if c == 'ー' {
            if let Some(v) = last_vowel {
                out.push(v);
            }
            geminate = false;
            i += 1;
            continue;
        }

        // Try 2-char digraph first (e.g. きゃ -> kya, しょ -> sho)
        if i + 1 < chars.len() {
            let next_hira = to_hiragana(chars[i + 1]);
            if let Some(di) = kana_digraph(hira, next_hira) {
                push_with_geminate(&mut out, di, &mut geminate);
                last_vowel = di.chars().last().filter(|ch| "aeiou".contains(*ch));
                i += 2;
                continue;
            }
        }

        if let Some(rom) = kana_single(hira) {
            push_with_geminate(&mut out, rom, &mut geminate);
            last_vowel = rom.chars().last().filter(|ch| "aeiou".contains(*ch));
            i += 1;
            continue;
        }

        geminate = false;
        last_vowel = None;
        out.push(c);
        i += 1;
    }

    let trimmed = out.trim().to_string();
    if trimmed.is_empty() || trimmed == text.trim() {
        None
    } else {
        Some(trimmed)
    }
}

fn push_with_geminate(out: &mut String, rom: &str, geminate: &mut bool) {
    if *geminate {
        if let Some(first) = rom.chars().next() {
            if first == 'c' && rom.starts_with("ch") {
                out.push('t');
            } else if !"aeiou".contains(first) {
                out.push(first);
            }
        }
        *geminate = false;
    }
    out.push_str(rom);
}

fn to_hiragana(c: char) -> char {
    let cp = c as u32;
    if (0x30A1..=0x30F6).contains(&cp) {
        char::from_u32(cp - 0x60).unwrap_or(c)
    } else {
        c
    }
}

fn kana_digraph(a: char, b: char) -> Option<&'static str> {
    match (a, b) {
        ('き', 'ゃ') => Some("kya"),
        ('き', 'ゅ') => Some("kyu"),
        ('き', 'ょ') => Some("kyo"),
        ('ぎ', 'ゃ') => Some("gya"),
        ('ぎ', 'ゅ') => Some("gyu"),
        ('ぎ', 'ょ') => Some("gyo"),
        ('し', 'ゃ') => Some("sha"),
        ('し', 'ゅ') => Some("shu"),
        ('し', 'ょ') => Some("sho"),
        ('じ', 'ゃ') | ('ぢ', 'ゃ') => Some("ja"),
        ('じ', 'ゅ') | ('ぢ', 'ゅ') => Some("ju"),
        ('じ', 'ょ') | ('ぢ', 'ょ') => Some("jo"),
        ('ち', 'ゃ') => Some("cha"),
        ('ち', 'ゅ') => Some("chu"),
        ('ち', 'ょ') => Some("cho"),
        ('に', 'ゃ') => Some("nya"),
        ('に', 'ゅ') => Some("nyu"),
        ('に', 'ょ') => Some("nyo"),
        ('ひ', 'ゃ') => Some("hya"),
        ('ひ', 'ゅ') => Some("hyu"),
        ('ひ', 'ょ') => Some("hyo"),
        ('び', 'ゃ') => Some("bya"),
        ('び', 'ゅ') => Some("byu"),
        ('び', 'ょ') => Some("byo"),
        ('ぴ', 'ゃ') => Some("pya"),
        ('ぴ', 'ゅ') => Some("pyu"),
        ('ぴ', 'ょ') => Some("pyo"),
        ('み', 'ゃ') => Some("mya"),
        ('み', 'ゅ') => Some("myu"),
        ('み', 'ょ') => Some("myo"),
        ('り', 'ゃ') => Some("rya"),
        ('り', 'ゅ') => Some("ryu"),
        ('り', 'ょ') => Some("ryo"),
        _ => None,
    }
}

fn kana_single(c: char) -> Option<&'static str> {
    match c {
        'あ' | 'ぁ' => Some("a"),
        'い' | 'ぃ' => Some("i"),
        'う' | 'ぅ' => Some("u"),
        'え' | 'ぇ' => Some("e"),
        'お' | 'ぉ' => Some("o"),
        'か' => Some("ka"),
        'き' => Some("ki"),
        'く' => Some("ku"),
        'け' => Some("ke"),
        'こ' => Some("ko"),
        'が' => Some("ga"),
        'ぎ' => Some("gi"),
        'ぐ' => Some("gu"),
        'げ' => Some("ge"),
        'ご' => Some("go"),
        'さ' => Some("sa"),
        'し' => Some("shi"),
        'す' => Some("su"),
        'せ' => Some("se"),
        'そ' => Some("so"),
        'ざ' => Some("za"),
        'じ' | 'ぢ' => Some("ji"),
        'ず' | 'づ' => Some("zu"),
        'ぜ' => Some("ze"),
        'ぞ' => Some("zo"),
        'た' => Some("ta"),
        'ち' => Some("chi"),
        'つ' => Some("tsu"),
        'て' => Some("te"),
        'と' => Some("to"),
        'だ' => Some("da"),
        'で' => Some("de"),
        'ど' => Some("do"),
        'な' => Some("na"),
        'に' => Some("ni"),
        'ぬ' => Some("nu"),
        'ね' => Some("ne"),
        'の' => Some("no"),
        'は' => Some("ha"),
        'ひ' => Some("hi"),
        'ふ' => Some("fu"),
        'へ' => Some("he"),
        'ほ' => Some("ho"),
        'ば' => Some("ba"),
        'び' => Some("bi"),
        'ぶ' => Some("bu"),
        'べ' => Some("be"),
        'ぼ' => Some("bo"),
        'ぱ' => Some("pa"),
        'ぴ' => Some("pi"),
        'ぷ' => Some("pu"),
        'ぺ' => Some("pe"),
        'ぽ' => Some("po"),
        'ま' => Some("ma"),
        'み' => Some("mi"),
        'む' => Some("mu"),
        'め' => Some("me"),
        'も' => Some("mo"),
        'や' | 'ゃ' => Some("ya"),
        'ゆ' | 'ゅ' => Some("yu"),
        'よ' | 'ょ' => Some("yo"),
        'ら' => Some("ra"),
        'り' => Some("ri"),
        'る' => Some("ru"),
        'れ' => Some("re"),
        'ろ' => Some("ro"),
        'わ' | 'ゎ' => Some("wa"),
        'ゐ' => Some("i"),
        'ゑ' => Some("e"),
        'を' => Some("o"),
        'ん' => Some("n"),
        'ゔ' => Some("vu"),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn romanizes_korean_hangul_lines() {
        assert_eq!(
            romanize_line("사랑해"),
            Some("saranghae".to_string())
        );
        assert_eq!(
            romanize_line("Hey 다 있는 거야"),
            Some("Hey da itneun geoya".to_string())
        );
    }

    #[test]
    fn romanizes_japanese_hiragana_and_katakana() {
        assert_eq!(
            romanize_line("さくら"),
            Some("sakura".to_string())
        );
        assert_eq!(
            romanize_line("ありがとう"),
            Some("arigatou".to_string())
        );
        assert_eq!(
            romanize_line("コーヒー"),
            Some("koohii".to_string())
        );
        assert_eq!(
            romanize_line("まって"),
            Some("matte".to_string())
        );
        assert_eq!(
            romanize_line("しゃしん"),
            Some("shashin".to_string())
        );
    }

    #[test]
    fn skips_latin_only_lyrics() {
        assert_eq!(romanize_line("Segala hal ku upayakan untuk melindungi"), None);
        assert_eq!(romanize_line("I really want to stay at your house"), None);
    }
}
