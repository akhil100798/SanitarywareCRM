import React, { useEffect, useRef, useState } from 'react';
import { Animated, Easing, Modal, Pressable, StyleSheet, View } from 'react-native';
import { useTheme } from '../context/ThemeContext';

/**
 * 60fps spring press feedback button container (scale: 0.97 on press).
 */
export const ScalePressable = ({
  children,
  onPress,
  disabled,
  style,
  containerStyle,
  scaleTo = 0.97,
  ...rest
}) => {
  const scale = useRef(new Animated.Value(1)).current;
  const flat = StyleSheet.flatten(style) || {};
  const outerLayout = {};
  if (flat.flex !== undefined) outerLayout.flex = flat.flex;
  if (flat.flexGrow !== undefined) outerLayout.flexGrow = flat.flexGrow;
  if (flat.flexShrink !== undefined) outerLayout.flexShrink = flat.flexShrink;
  if (flat.flexBasis !== undefined) outerLayout.flexBasis = flat.flexBasis;
  if (flat.alignSelf !== undefined) outerLayout.alignSelf = flat.alignSelf;

  const animateTo = (value) => {
    Animated.spring(scale, {
      toValue: value,
      useNativeDriver: true,
      speed: 38,
      bounciness: 4
    }).start();
  };

  return (
    <Pressable
      disabled={disabled}
      onPress={onPress}
      onPressIn={() => !disabled && animateTo(scaleTo)}
      onPressOut={() => animateTo(1)}
      style={[outerLayout, containerStyle]}
      {...rest}
    >
      <Animated.View style={[style, { transform: [{ scale }] }]}>{children}</Animated.View>
    </Pressable>
  );
};

/**
 * Staggered entrance animation (fade + slight vertical slide) on mount.
 */
export const StaggeredFadeSlide = ({ index = 0, delayStep = 45, children, style }) => {
  const opacity = useRef(new Animated.Value(0)).current;
  const translateY = useRef(new Animated.Value(10)).current;

  useEffect(() => {
    const delay = Math.min(index, 8) * delayStep;
    Animated.parallel([
      Animated.timing(opacity, {
        toValue: 1,
        duration: 240,
        delay,
        easing: Easing.out(Easing.cubic),
        useNativeDriver: true
      }),
      Animated.timing(translateY, {
        toValue: 0,
        duration: 260,
        delay,
        easing: Easing.out(Easing.cubic),
        useNativeDriver: true
      })
    ]).start();
  }, [index, delayStep, opacity, translateY]);

  return (
    <Animated.View style={[style, { opacity, transform: [{ translateY }] }]}>
      {children}
    </Animated.View>
  );
};

/**
 * Animated numeric / currency KPI counter.
 */
export const AnimatedCounter = ({ value = 0, formatter, style, numberOfLines = 1 }) => {
  const target = Number.isFinite(Number(value)) ? Number(value) : 0;
  const anim = useRef(new Animated.Value(target)).current;
  const [displayValue, setDisplayValue] = useState(target);

  useEffect(() => {
    const id = anim.addListener(({ value: v }) => {
      setDisplayValue(v);
    });
    Animated.timing(anim, {
      toValue: target,
      duration: 420,
      easing: Easing.out(Easing.cubic),
      useNativeDriver: false
    }).start();

    return () => {
      anim.removeListener(id);
    };
  }, [anim, target]);

  const text = formatter
    ? formatter(Math.round(displayValue))
    : Math.round(displayValue).toLocaleString('en-IN');

  return (
    <Animated.Text style={style} numberOfLines={numberOfLines}>
      {text}
    </Animated.Text>
  );
};

/**
 * Smooth animated bottom-sheet Modal wrapper with fade overlay and spring slide-up.
 */
export const AnimatedBottomSheet = ({
  visible,
  onClose,
  children,
  sheetStyle,
  maxHeight = '90%'
}) => {
  const { colors } = useTheme();
  const opacity = useRef(new Animated.Value(0)).current;
  const translateY = useRef(new Animated.Value(40)).current;

  useEffect(() => {
    if (visible) {
      opacity.setValue(0);
      translateY.setValue(40);
      Animated.parallel([
        Animated.timing(opacity, {
          toValue: 1,
          duration: 200,
          useNativeDriver: true
        }),
        Animated.spring(translateY, {
          toValue: 0,
          speed: 22,
          bounciness: 4,
          useNativeDriver: true
        })
      ]).start();
    }
  }, [visible, opacity, translateY]);

  return (
    <Modal visible={visible} transparent animationType="none" onRequestClose={onClose}>
      <Animated.View style={[styles.overlay, { backgroundColor: colors.overlay, opacity }]}>
        <Pressable style={StyleSheet.absoluteFill} onPress={onClose} />
        <Animated.View
          style={[
            styles.sheet,
            {
              backgroundColor: colors.surface,
              borderColor: colors.border,
              maxHeight,
              transform: [{ translateY }]
            },
            sheetStyle
          ]}
        >
          <View style={[styles.handle, { backgroundColor: colors.border }]} />
          {children}
        </Animated.View>
      </Animated.View>
    </Modal>
  );
};

const styles = StyleSheet.create({
  overlay: {
    flex: 1,
    justifyContent: 'flex-end'
  },
  sheet: {
    borderTopLeftRadius: 20,
    borderTopRightRadius: 20,
    borderTopWidth: 1,
    overflow: 'hidden'
  },
  handle: {
    alignSelf: 'center',
    borderRadius: 999,
    height: 4,
    marginTop: 8,
    width: 36
  }
});
