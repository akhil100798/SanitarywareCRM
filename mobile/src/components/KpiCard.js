import React from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { useTheme } from '../context/ThemeContext';
import { typography } from '../theme/tokens';
import { ScalePressable } from './AnimatedPrimitives';

const KpiCard = ({
  label,
  value,
  subtitle,
  delta,
  deltaType = 'positive',
  icon: Icon,
  tone,
  onPress,
  style,
  valueNode
}) => {
  const { colors } = useTheme();
  const accentColor = tone || colors.primary;

  const content = (
    <View
      style={[
        styles.card,
        { backgroundColor: colors.surface, borderColor: colors.border },
        style
      ]}
    >
      <View style={styles.topRow}>
        <Text style={[styles.label, { color: colors.muted }]} numberOfLines={1}>
          {label}
        </Text>
        {Icon ? (
          <View style={[styles.iconBox, { backgroundColor: `${accentColor}18` }]}>
            <Icon size={15} color={accentColor} />
          </View>
        ) : null}
      </View>

      {valueNode || (
        <Text style={[styles.value, typography.tabularNumber, { color: colors.text }]} numberOfLines={1}>
          {value}
        </Text>
      )}

      {delta || subtitle ? (
        <View style={styles.bottomRow}>
          {delta ? (
            <Text
              style={[
                styles.delta,
                { color: deltaType === 'negative' ? colors.danger : colors.success }
              ]}
              numberOfLines={1}
            >
              {delta}
            </Text>
          ) : null}
          {subtitle ? (
            <Text style={[styles.subtitle, { color: colors.muted }]} numberOfLines={1}>
              {subtitle}
            </Text>
          ) : null}
        </View>
      ) : null}
    </View>
  );

  if (onPress) {
    return (
      <ScalePressable accessibilityRole="button" onPress={onPress}>
        {content}
      </ScalePressable>
    );
  }

  return content;
};

const styles = StyleSheet.create({
  card: {
    borderRadius: 12,
    borderWidth: 1,
    padding: 14,
    justifyContent: 'space-between'
  },
  topRow: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: 6
  },
  label: {
    fontSize: 11,
    fontWeight: '800',
    letterSpacing: 0.5,
    textTransform: 'uppercase',
    flex: 1,
    marginRight: 6
  },
  iconBox: {
    width: 26,
    height: 26,
    borderRadius: 7,
    alignItems: 'center',
    justifyContent: 'center'
  },
  value: {
    fontSize: 20,
    fontWeight: '900',
    letterSpacing: -0.3,
    marginBottom: 4
  },
  bottomRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6
  },
  delta: {
    fontSize: 11,
    fontWeight: '800'
  },
  subtitle: {
    fontSize: 11,
    fontWeight: '500'
  }
});

export default KpiCard;
