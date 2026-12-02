import React, { useContext } from 'react';
import { StyleSheet, View } from 'react-native';
import { BottomTabBarHeightContext } from '@react-navigation/bottom-tabs';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useTheme } from '../context/ThemeContext';

const Screen = ({ children, padded = true, safeTop = true }) => {
  const { colors } = useTheme();
  const insets = useSafeAreaInsets();
  const tabBarHeight = useContext(BottomTabBarHeightContext);

  return (
    <View
      style={[
        styles.safeArea,
        {
          backgroundColor: colors.background,
          paddingTop: safeTop ? insets.top : 0,
          paddingBottom: tabBarHeight == null ? insets.bottom : 0,
          paddingLeft: insets.left,
          paddingRight: insets.right
        }
      ]}
    >
      <View style={[styles.content, padded && styles.padded]}>{children}</View>
    </View>
  );
};

const styles = StyleSheet.create({
  safeArea: {
    flex: 1
  },
  content: {
    flex: 1
  },
  padded: {
    padding: 16
  }
});

export default Screen;
