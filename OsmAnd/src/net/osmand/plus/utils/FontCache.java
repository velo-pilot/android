package net.osmand.plus.utils;

import static android.graphics.Typeface.BOLD;
import static android.graphics.Typeface.NORMAL;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build.VERSION;
import android.os.Build.VERSION_CODES;
import android.util.Pair;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import net.osmand.plus.R;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class FontCache {

	public static final int FONT_WEIGHT_NORMAL = 400;
	public static final int FONT_WEIGHT_MEDIUM = 500;

	private static final Map<Pair<Typeface, Integer>, Typeface> FONT_MAP = new ConcurrentHashMap<>();

	@Nullable
	private static Typeface defaultFont;

	/**
	 * Font used instead of the system font when no original typeface is given, see
	 * OsmandApplication#setupDefaultFont
	 */
	public static void setDefaultFont(@Nullable Typeface font) {
		defaultFont = font;
		FONT_MAP.clear();
	}

	/** The app font, or the system font when the app themes set none. */
	@NonNull
	public static Typeface getDefaultFont() {
		return defaultFont != null ? defaultFont : Typeface.DEFAULT;
	}

	/** DINish, which looks like the letters and numbers on road signs. */
	@NonNull
	public static Typeface getRoadSignFont(@NonNull Context context) {
		Typeface font = ResourcesCompat.getFont(context, R.font.dinish_semibold);
		return font != null ? font : getMediumFont();
	}

	/** Shows the number of a road sign in the road sign font, in the middle of the view. */
	public static void setRoadSignFont(@NonNull TextView number) {
		number.setTypeface(getRoadSignFont(number.getContext()));
		number.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> centerDigits(number));
	}

	/** DINish has more room above its digits than below them, so a centered line of text is a bit too low. */
	public static void centerDigits(@NonNull TextView number) {
		if (number.getLayout() != null) {
			Rect digit = new Rect();
			number.getPaint().getTextBounds("0", 0, 1, digit);
			float center = (number.getPaddingTop() + number.getHeight() - number.getPaddingBottom()) / 2f;
			number.setTranslationY(center - number.getBaseline() - digit.exactCenterY());
		}
	}

	@NonNull
	public static Typeface getMediumFont() {
		return getFont(null, FONT_WEIGHT_MEDIUM);
	}

	@NonNull
	public static Typeface getNormalFont() {
		return getFont(null, FONT_WEIGHT_NORMAL);
	}

	@NonNull
	public static Typeface getMediumFont(@Nullable Typeface original) {
		return getFont(original, FONT_WEIGHT_MEDIUM);
	}

	@NonNull
	public static Typeface getNormalFont(@Nullable Typeface original) {
		return getFont(original, FONT_WEIGHT_NORMAL);
	}

	@NonNull
	public static Typeface getFont(@Nullable Typeface original, int weight) {
		if (original == null) {
			original = defaultFont;
		}
		Pair<Typeface, Integer> pair = Pair.create(original, weight);

		Typeface typeface = FONT_MAP.get(pair);
		if (typeface == null) {
			if (VERSION.SDK_INT >= VERSION_CODES.P) {
				boolean italic = original != null && original.isItalic();
				typeface = Typeface.create(original, weight, italic);
			} else {
				typeface = Typeface.create(original, weight > FONT_WEIGHT_NORMAL ? BOLD : NORMAL);
			}
			FONT_MAP.put(pair, typeface);
		}
		return typeface;
	}
}
