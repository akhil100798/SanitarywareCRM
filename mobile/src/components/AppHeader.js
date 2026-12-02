import React from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { ArrowLeft, Moon, Sun } from 'lucide-react-native';
import { useTheme } from '../context/ThemeContext';

const AppHeader = ({
  title,
  subtitle,
  onBack,
  rightAction,
  rightIcon: RightIcon,
  onRightPress,
  showThemeToggle = false,
  style
}) => {
  const { colors, isDark, toggleTheme } = useTheme();
  const headerBg = isDark ? colors.surface : colors.primary;
  const headerBorder = isDark ? colors.border : colors.primaryDark;
  const titleColor = isDark ? colors.text : colors.white;
  const subtitleColor = isDark ? colors.muted : '#ccfbf1';

  return (
    <View style={[styles.header, { backgroundColor: headerBg, borderBottomColor: headerBorder }, style]}>
      <View style={styles.left}>
        {onBack ? (
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Go back"
            onPress={onBack}
            style={({ pressed }) => [
              styles.iconBtn,
              pressed && { backgroundColor: isDark ? colors.border : colors.primaryDark }
            ]}
          >
            <ArrowLeft size={22} color={titleColor} strokeWidth={2.2} />
          </Pressable>
        ) : null}
        <View style={styles.titleWrap}>
          <Text style={[styles.title, { color: titleColor }]} numberOfLines={1}>
            {title}
          </Text>
          {subtitle ? (
            <Text style={[styles.subtitle, { color: subtitleColor }]} numberOfLines={1}>
              {subtitle}
            </Text>
          ) : null}
        </View>
      </View>

      <View style={styles.right}>
        {showThemeToggle ? (
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={isDark ? 'Switch to light theme' : 'Switch to dark theme'}
            onPress={toggleTheme}
            style={({ pressed }) => [
              styles.iconBtn,
              pressed && { backgroundColor: isDark ? colors.border : colors.primaryDark }
            ]}
          >
            {isDark ? (
              <Sun size={18} color={colors.primary} strokeWidth={2.2} />
            ) : (
              <Moon size={18} color={colors.white} strokeWidth={2.2} />
            )}
          </Pressable>
        ) : null}
        {rightAction || (RightIcon ? (
          <Pressable
            accessibilityRole="button"
            onPress={onRightPress}
            style={({ pressed }) => [
              styles.iconBtn,
              pressed && { backgroundColor: isDark ? colors.border : colors.primaryDark }
            ]}
          >
            <RightIcon size={20} color={titleColor} strokeWidth={2.2} />
          </Pressable>
        ) : null)}
      </View>
    </View>
  );
};

const styles = StyleSheet.create({
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 16,
    paddingVertical: 14,
    borderBottomWidth: 1
  },
  left: {
    flexDirection: 'row',
    alignItems: 'center',
    flex: 1,
    gap: 12
  },
  titleWrap: {
    flex: 1
  },
  title: {
    fontSize: 18,
    fontWeight: '900',
    letterSpacing: -0.2
  },
  subtitle: {
    fontSize: 11,
    fontWeight: '600',
    marginTop: 1
  },
  right: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6
  },
  iconBtn: {
    width: 36,
    height: 36,
    borderRadius: 8,
    alignItems: 'center',
    justifyContent: 'center'
  }
});

export default AppHeader;
