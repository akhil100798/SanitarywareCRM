import React from 'react';
import { ActivityIndicator, StyleSheet, Text } from 'react-native';
import { useTheme } from '../context/ThemeContext';
import { ScalePressable } from './AnimatedPrimitives';

export const PrimaryButton = ({
  label,
  onPress,
  disabled,
  loading,
  icon: Icon,
  style,
  textStyle
}) => {
  const { colors } = useTheme();
  return (
    <ScalePressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled: !!(disabled || loading), busy: !!loading }}
      disabled={disabled || loading}
      onPress={onPress}
      style={[
        styles.primary,
        { backgroundColor: colors.primary },
        (disabled || loading) && styles.disabled,
        style
      ]}
    >
      {loading ? (
        <ActivityIndicator color={colors.white} size="small" />
      ) : (
        <>
          {Icon ? <Icon size={18} color={colors.white} strokeWidth={2.2} style={styles.icon} /> : null}
          <Text style={[styles.primaryText, { color: colors.white }, textStyle]}>{label}</Text>
        </>
      )}
    </ScalePressable>
  );
};

export const SecondaryButton = ({
  label,
  onPress,
  disabled,
  loading,
  icon: Icon,
  style,
  textStyle
}) => {
  const { colors } = useTheme();
  return (
    <ScalePressable
      accessibilityRole="button"
      accessibilityLabel={label}
      accessibilityState={{ disabled: !!(disabled || loading), busy: !!loading }}
      disabled={disabled || loading}
      onPress={onPress}
      style={[
        styles.secondary,
        { backgroundColor: colors.surface, borderColor: colors.border },
        (disabled || loading) && styles.disabled,
        style
      ]}
    >
      {loading ? (
        <ActivityIndicator color={colors.text} size="small" />
      ) : (
        <>
          {Icon ? <Icon size={18} color={colors.text} strokeWidth={2.2} style={styles.icon} /> : null}
          <Text style={[styles.secondaryText, { color: colors.text }, textStyle]}>{label}</Text>
        </>
      )}
    </ScalePressable>
  );
};

const styles = StyleSheet.create({
  primary: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 10,
    minHeight: 46,
    paddingHorizontal: 16,
    paddingVertical: 12
  },
  primaryText: {
    fontSize: 14,
    fontWeight: '800'
  },
  secondary: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
    borderRadius: 10,
    minHeight: 46,
    paddingHorizontal: 16,
    paddingVertical: 12
  },
  secondaryText: {
    fontSize: 14,
    fontWeight: '800'
  },
  icon: {
    marginRight: 6
  },
  disabled: {
    opacity: 0.55
  }
});
