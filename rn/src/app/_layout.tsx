import { Slot } from 'expo-router';
import { LookProvider } from '../design/look';
export default function Root() { return <LookProvider><Slot /></LookProvider>; }
