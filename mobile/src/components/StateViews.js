import React from 'react';
import { ActivityIndicator, StyleSheet, Text, TouchableOpacity, View } from 'react-native';
import { useTheme } from '../context/ThemeContext';

export const LoadingView = ({ label = 'Loading...' }) => {
  const { colors } = useTheme();
  return (
    <View style={styles.center}>
      <ActivityIndicator color={colors.primary} size="large" />
      <Text style={[styles.muted, { color: colors.muted }]}>{label}</Text>
    </View>
  );
};

export const EmptyView = ({ title = 'Nothing here yet', message }) => {
  const { colors } = useTheme();
  return (
    <View style={styles.center}>
      <Text style={[styles.title, { color: colors.text }]}>{title}</Text>
      {message ? <Text style={[styles.muted, { color: colors.muted }]}>{message}</Text> : null}
    </View>
  );
};

export const ErrorView = ({ message, onRetry, onLogout }) => {
  const { colors } = useTheme();
  return (
    <View style={styles.center}>
      <Text style={[styles.title, { color: colors.text }]}>Could not load data</Text>
      <Text style={[styles.muted, { color: colors.muted }]}>{message}</Text>
      {onRetry ? (
        <TouchableOpacity style={[styles.button, { backgroundColor: colors.primary }]} onPress={onRetry}>
          <Text style={[styles.buttonText, { color: colors.white }]}>Retry</Text>
        </TouchableOpacity>
      ) : null}
      {onLogout ? (
        <TouchableOpacity
          accessibilityRole="button"
          style={[styles.logoutButton, { borderColor: colors.border }]}
          onPress={onLogout}
        >
          <Text style={[styles.logoutButtonText, { color: colors.text }]}>Sign out</Text>
        </TouchableOpacity>
      ) : null}
    </View>
  );
};

const styles = StyleSheet.create({
  center: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    padding: 24
  },
  title: {
    fontSize: 18,
    fontWeight: '700',
    marginBottom: 8,
    textAlign: 'center'
  },
  muted: {
    fontSize: 14,
    marginTop: 10,
    textAlign: 'center'
  },
  button: {
    borderRadius: 8,
    marginTop: 18,
    paddingHorizontal: 18,
    paddingVertical: 10
  },
  buttonText: {
    fontWeight: '700'
  },
  logoutButton: {
    borderRadius: 8,
    borderWidth: 1,
    marginTop: 12,
    paddingHorizontal: 18,
    paddingVertical: 10
  },
  logoutButtonText: {
    fontWeight: '700'
  }
});
